// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.feed

import io.github.vondor.simplerssfeed.core.isAsciiDigit
import io.github.vondor.simplerssfeed.core.isAsciiLetter
import io.github.vondor.simplerssfeed.core.isJsSpace
import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern
import kotlin.math.roundToLong

/** Reads the dates of feeds. */
internal object FeedDates {
    private const val MINUTE_MS = 60_000L
    private const val DAY_MS = 24 * 60 * MINUTE_MS

    /** Longer text is never one of the [OTHER_FORMS]; this keeps patterns away from long text. */
    private const val LONGEST_OTHER_FORM = 80

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")
    private val FULL_MONTHS =
        listOf(
            "january",
            "february",
            "march",
            "april",
            "may",
            "june",
            "july",
            "august",
            "september",
            "october",
            "november",
            "december",
        )

    // Offsets in minutes of the zone names RFC 822 defines, plus a few that
    // feeds use anyway. A name not listed here counts as UTC.
    private val ZONE_OFFSETS =
        mapOf(
            "ut" to 0,
            "utc" to 0,
            "gmt" to 0,
            "z" to 0,
            "est" to -300,
            "edt" to -240,
            "cst" to -360,
            "cdt" to -300,
            "mst" to -420,
            "mdt" to -360,
            "pst" to -480,
            "pdt" to -420,
            "akst" to -540,
            "akdt" to -480,
            "hst" to -600,
            "bst" to 60,
            "ist" to 60,
            "wet" to 0,
            "west" to 60,
            "cet" to 60,
            "cest" to 120,
            "met" to 60,
            "mest" to 120,
            "eet" to 120,
            "eest" to 180,
            "msk" to 180,
            "jst" to 540,
            "kst" to 540,
            "aest" to 600,
            "aedt" to 660,
        )

    /**
     * Milliseconds since the epoch, or null when the text is no date: RFC 822 as
     * in RSS, otherwise ISO 8601 as in Atom and the few plain forms the
     * original's engine also takes. [zone] is used for those without a zone;
     * RFC 822 dates without one count as UTC.
     */
    fun parse(
        text: String,
        zone: ZoneId,
    ): Long? = parseRfc822(text) ?: parseOther(text, zone)

    /** "Tue, 3 Jun 2025 09:00:00 GMT", with weekday, seconds, zone and a comment "(PDT)" optional. */
    fun parseRfc822(text: String): Long? {
        val c = Cursor(text)
        c.skipSpaces()
        if (c.letters() > 0) {
            c.skip('.')
            c.skip(',')
            c.skipSpaces()
        }
        val day = c.digits(1, 2) ?: return null
        if (!c.skipGap()) return null
        val monthStart = c.at
        if (c.letters() < 3) return null
        val month = MONTHS.indexOf(text.substring(monthStart, monthStart + 3).lowercase(Locale.ROOT))
        c.skip('.')
        if (!c.skipGap()) return null
        val yearStart = c.at
        val year = c.digits(2, 4) ?: return null
        val yearLength = c.at - yearStart
        if (c.skipSpaces() == 0) return null
        val hour = c.digits(1, 2) ?: return null
        if (!c.skip(':')) return null
        val minute = c.digits(2, 2) ?: return null
        val second = if (c.skip(':')) c.digits(2, 2) ?: return null else 0
        c.skipSpaces()
        val offset = c.zone() ?: return null
        c.skipSpaces()
        if (c.skip('(')) {
            c.at = text.indexOf(')', c.at) + 1
            if (c.at == 0) return null
            c.skipSpaces()
        }
        if (c.at != text.length) return null
        if (month < 0 || day !in 1..31 || hour > 23 || minute > 59 || second > 60) return null
        val fullYear =
            when {
                yearLength == 2 -> year + if (year < 50) 2000 else 1900

                // JavaScript's Date.UTC reads the years 0 to 99 as 1900 to 1999.
                yearLength == 3 || year < 100 -> year + 1900

                else -> year
            }
        // A leap second (60) is read as 59. Day 31 of a short month runs into the next one.
        return dayMs(fullYear, month + 1, day) +
            (hour * 60 + minute - offset) * MINUTE_MS + second.coerceAtMost(59) * 1000L
    }

    private class Cursor(
        private val text: String,
    ) {
        var at = 0

        private fun peek(): Char? = text.getOrNull(at)

        fun skip(c: Char): Boolean = (peek() == c).also { if (it) at++ }

        fun skipSpaces(): Int = skipWhile(::isJsSpace)

        fun skipGap(): Boolean = skipWhile { isJsSpace(it) || it == '-' } > 0

        fun letters(): Int = skipWhile(::isAsciiLetter)

        fun digits(
            min: Int,
            max: Int,
        ): Int? {
            val start = at
            val count = skipWhile(::isAsciiDigit)
            return if (count in min..max) text.substring(start, at).toInt() else null
        }

        /** Minutes east of UTC; 0 when there is no zone, null when it is malformed. */
        fun zone(): Int? {
            val start = at
            val sign = peek()
            if (sign == '+' || sign == '-') {
                at++
                val hoursStart = at
                skipWhile(::isAsciiDigit)
                val digits = text.substring(hoursStart, at)
                val offset =
                    when {
                        // "+0200"
                        digits.length == 4 -> digits.toInt().let { it / 100 * 60 + it % 100 }

                        // "+02:00" and "+2:00"
                        digits.length in 1..2 && skip(':') -> digits.toInt() * 60 + (digits(2, 2) ?: return null)

                        else -> return null
                    }
                return if (sign == '-') -offset else offset
            }
            if (letters() > 5) return null
            return ZONE_OFFSETS[text.substring(start, at).lowercase(Locale.ROOT)] ?: 0
        }

        private inline fun skipWhile(matches: (Char) -> Boolean): Int {
            val start = at
            while (at < text.length && matches(text[at])) at++
            return at - start
        }
    }

    // The forms besides RFC 822 that the original reads through the engine's own
    // Date: worked out from what that engine answers, not from its code. The
    // groups are named by position in the readers below.
    private const val CLOCK = "([0-9]{2}):([0-9]{2})(?::([0-9]{2})(?:[.,]([0-9]+))?)?"
    private const val OFFSET = "Z|z|[+-][0-9]{2}(?::?[0-9]{2})?|[+-][0-9]:[0-9]{2}"

    /** "2026-11-17T10:00:00Z"; month, day, minutes and seconds may be missing. */
    private val ISO =
        Pattern.compile(
            "([+-][0-9]{6}|[0-9]{4})(?:-([0-9]{2})(?:-([0-9]{2}))?)?" +
                "(?:[Tt]([0-9]{2})(?::([0-9]{2})(?::([0-9]{2})(?:[.,]([0-9]+))?)?)?($OFFSET)?)?",
        )

    /** "2026-11-17 10:00:00 +0200", also with "/" or "." in the date. */
    private val SPACED =
        Pattern.compile("([0-9]{4})([-/.:])([0-9]{2})\\2([0-9]{2})(?: $CLOCK(?: ?($OFFSET|UTC|GMT))?)?")

    /** "11/17/2026 10:00 AM" */
    private val SLASHES =
        Pattern.compile("([0-9]{1,2})/([0-9]{1,2})/([0-9]{4})(?:,? ([0-9]{2}):([0-9]{2})(?: ([AaPp])[Mm])?)?")

    /** "Nov 17, 2026 10:00:00" */
    private val MONTH_FIRST =
        Pattern.compile("(?!.*,.*,)([A-Za-z]+) ([0-9]{1,2}),? ([0-9]{4})(?:,? ([0-9]{2}):([0-9]{2})(?::([0-9]{2}))?)?")

    /** "17 November 2026" */
    private val DAY_FIRST =
        Pattern.compile("(?!.*,.*,)([0-9]{1,2}) ([A-Za-z]+),? ([0-9]{4})(?:,? ([0-9]{2}):([0-9]{2})(?::([0-9]{2}))?)?")

    /** "Tue Nov 17 10:00:00 2026" */
    private val TIME_BEFORE_YEAR =
        Pattern.compile(
            "[A-Za-z]{3} ([A-Z][a-z]{2}) ([0-9]{1,2}) ([0-9]{2}):([0-9]{2})(?::([0-9]{2}))? ([0-9]{4})" +
                "(?: (?:UTC|GMT)?([+-][0-9]{2}:?[0-9]{2})?)?",
        )

    private val OTHER_FORMS: List<Pair<Pattern, (Matcher, ZoneId) -> Long?>> =
        listOf(
            ISO to ::readIso,
            SPACED to ::readSpaced,
            SLASHES to ::readSlashes,
            MONTH_FIRST to { m, zone -> readNamed(m, zone, month = 1, day = 2) },
            DAY_FIRST to { m, zone -> readNamed(m, zone, month = 2, day = 1) },
            TIME_BEFORE_YEAR to ::readTimeBeforeYear,
        )

    private fun parseOther(
        text: String,
        zone: ZoneId,
    ): Long? {
        if (text.isEmpty() || text.length > LONGEST_OTHER_FORM) return null
        for ((form, read) in OTHER_FORMS) {
            val m = form.matcher(text)
            if (m.matches()) return read(m, zone)
        }
        return null
    }

    private fun readIso(
        m: Matcher,
        zone: ZoneId,
    ): Long? {
        val year = m.group(1)!!.toInt()
        val month = m.number(2) ?: 1
        val day = m.number(3) ?: 1
        // Like the original: month 0 is the one before January, day 0 the one before the 1st.
        if (month > 12 || day > 31) return null
        val time = clockMs(m.number(4) ?: 0, m.number(5), m.number(6), m.group(7)) ?: return null
        // Like the original: a date alone is UTC, a time without a zone is local.
        val offset = if (m.group(4) == null) "Z" else m.group(8)
        return at(dayMs(year, month, day) + time, offset, zone)
    }

    private fun readSpaced(
        m: Matcher,
        zone: ZoneId,
    ): Long? {
        val date = strictDayMs(m.number(1)!!, m.number(3)!!, m.number(4)!!) ?: return null
        val time = clockMs(m.number(5) ?: 0, m.number(6), m.number(7), m.group(8)) ?: return null
        return at(date + time, m.group(9), zone)
    }

    private fun readSlashes(
        m: Matcher,
        zone: ZoneId,
    ): Long? {
        val date = strictDayMs(m.number(3)!!, m.number(1)!!, m.number(2)!!) ?: return null
        var hour = m.number(4) ?: return date
        val half = m.group(6)?.lowercase(Locale.ROOT)
        if (half != null) {
            if (hour !in 1..12) return null
            hour = hour % 12 + if (half == "p") 12 else 0
        }
        if (hour > 23) return null
        return at(date + (clockMs(hour, m.number(5), null, null) ?: return null), null, zone)
    }

    private fun readNamed(
        m: Matcher,
        zone: ZoneId,
        month: Int,
        day: Int,
    ): Long? {
        val name = m.group(month)!!.lowercase(Locale.ROOT)
        val number = (if (name.length == 3) MONTHS else FULL_MONTHS).indexOf(name) + 1
        val date = strictDayMs(m.number(3)!!, number, m.number(day)!!) ?: return null
        val hour = m.number(4) ?: return date
        if (hour > 23) return null
        return at(date + (clockMs(hour, m.number(5), m.number(6), null) ?: return null), null, zone)
    }

    private fun readTimeBeforeYear(
        m: Matcher,
        zone: ZoneId,
    ): Long? {
        val month = MONTHS.indexOf(m.group(1)!!.lowercase(Locale.ROOT)) + 1
        val date = strictDayMs(m.number(6)!!, month, m.number(2)!!) ?: return null
        val time = clockMs(m.number(3)!!, m.number(4), m.number(5), null) ?: return null
        val named = m.end() > m.end(6)
        return at(date + time, m.group(7) ?: if (named) "Z" else null, zone)
    }

    private fun Matcher.number(group: Int): Int? = group(group)?.toInt()

    /** Milliseconds since midnight; 24:00 is the end of the day, second 60 the next minute. */
    private fun clockMs(
        hour: Int,
        minute: Int?,
        second: Int?,
        fraction: String?,
    ): Long? {
        if (hour > 24 || (minute ?: 0) > 59 || (second ?: 0) > 60) return null
        val ms = if (fraction == null) 0 else ("0.$fraction".toDouble() * 1000).roundToLong()
        return (hour * 60 + (minute ?: 0)) * MINUTE_MS + (second ?: 0) * 1000L + ms
    }

    /** The moment of a local date and time given as if it were UTC. */
    private fun at(
        localMs: Long,
        offset: String?,
        zone: ZoneId,
    ): Long? {
        if (offset == null) {
            val local = LocalDateTime.ofEpochSecond(Math.floorDiv(localMs, 1000L), 0, ZoneOffset.UTC)
            // Where the clocks change, the original counts by the time after the change.
            val offsetThere = zone.rules.getTransition(local)?.offsetAfter ?: zone.rules.getOffset(local)
            return localMs - offsetThere.totalSeconds * 1000L
        }
        val digits = (if (offset.getOrNull(2) == ':') "0" else "") + offset.filter(::isAsciiDigit).padEnd(4, '0')
        val hours = digits.substring(0, 2).toInt()
        val minutes = digits.substring(2, 4).toInt()
        if (hours > 23 || minutes > 59) return null
        val ms = (hours * 60 + minutes) * MINUTE_MS
        return if (offset.startsWith("-")) localMs + ms else localMs - ms
    }

    /** Like JavaScript, days beyond the end of a month run into the next one. */
    private fun dayMs(
        year: Int,
        month: Int,
        day: Int,
    ): Long = (LocalDate.of(year, 1, 1).plusMonths(month - 1L).toEpochDay() + day - 1) * DAY_MS

    private fun strictDayMs(
        year: Int,
        month: Int,
        day: Int,
    ): Long? =
        try {
            LocalDate.of(year, month, day).toEpochDay() * DAY_MS
        } catch (_: DateTimeException) {
            null
        }
}
