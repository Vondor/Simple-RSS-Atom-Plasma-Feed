// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import io.github.vondor.simplerssfeed.core.isAsciiDigit
import io.github.vondor.simplerssfeed.core.isAsciiLetter
import io.github.vondor.simplerssfeed.core.isJsSpace
import io.github.vondor.simplerssfeed.core.isJsWord
import java.util.BitSet
import java.util.Locale
import java.util.regex.Pattern
import java.util.regex.PatternSyntaxException

/**
 * A pattern with the meaning it has in the widget: a JavaScript regular
 * expression with the flag "i" and nothing else.
 *
 * The desktop's and Android's own engines read patterns by other rules than
 * JavaScript and also differ from each other. So the pattern is read here and
 * written again with only the parts both engines treat alike: groups,
 * quantifiers, lookarounds and sets of `\uXXXX`. Two steps make that possible:
 *
 * - Upper and lower case: pattern and text are both turned into the form
 *   JavaScript compares ([fold]), so the engine compares exactly.
 * - JavaScript without the flag "u" sees an emoji as two characters. The two
 *   halves are moved to private-use characters, which the engines treat as
 *   ordinary single ones.
 */
class JsRegex private constructor(
    private val pattern: Pattern,
) {
    /** Whether the pattern is found anywhere in [text]. */
    fun containsMatchIn(text: String): Boolean {
        val folded = CharArray(text.length) { fold(text[it]) }
        return try {
            pattern.matcher(String(folded)).find()
        } catch (_: StackOverflowError) {
            // Nested repetition over a very long text; not hiding is the safe side.
            false
        }
    }

    companion object {
        /** The pattern, or null when JavaScript would call it invalid. */
        fun compile(source: String): JsRegex? =
            try {
                JsRegex(Pattern.compile(JsRegexTranslator.translate(source)))
            } catch (_: PatternSyntaxException) {
                null
            } catch (_: StackOverflowError) {
                null
            }

        private const val SURROGATE_SHIFT = 0x800

        /** JavaScript's comparison form: upper case where that is one character and keeps ASCII apart. */
        private val FOLDED: CharArray by lazy {
            CharArray(Char.MAX_VALUE.code + 1) { code ->
                val c = code.toChar()
                when {
                    c.isSurrogate() -> {
                        c + SURROGATE_SHIFT
                    }

                    Character.toUpperCase(c) == c -> {
                        c
                    }

                    else -> {
                        val upper = c.toString().uppercase(Locale.ROOT)
                        if (upper.length != 1 || (c.code > 127 && upper[0].code < 128)) c else upper[0]
                    }
                }
            }
        }

        internal fun fold(c: Char): Char = FOLDED[c.code]
    }
}

/** Reads one JavaScript pattern from start to end and writes the equivalent. */
private class JsRegexTranslator(
    private val source: String,
    private val markGroups: Boolean,
) {
    private var at = 0
    private var opened = 0
    private val closed = BitSet()
    private val groupNames = HashMap<String, Int>()
    private val groupCount = countGroups()
    private var usesReferences = false

    private fun fail(why: String): Nothing = throw PatternSyntaxException(why, source, at)

    private fun peek(): Char? = source.getOrNull(at)

    private fun skip(text: String): Boolean = source.startsWith(text, at).also { if (it) at += text.length }

    private fun pattern(): String {
        val out = alternatives()
        if (at < source.length) fail("Unmatched )")
        return out
    }

    private fun alternatives(): String {
        val out = StringBuilder()
        while (true) {
            when (peek()) {
                null, ')' -> {
                    return out.toString()
                }

                '|' -> {
                    at++
                    out.append('|')
                }

                else -> {
                    out.append(term())
                }
            }
        }
    }

    private fun term(): String {
        val c = source[at]
        if (quantifier() != null) fail("Nothing to repeat")
        at++
        val atom =
            when (c) {
                '^' -> {
                    return "\\A"
                }

                '$' -> {
                    return "\\z"
                }

                '(' -> {
                    group()
                }

                '[' -> {
                    set(readSet())
                }

                '.' -> {
                    ANY_IN_LINE
                }

                '\\' -> {
                    if (skip("b")) return WORD_EDGE
                    if (skip("B")) return NO_WORD_EDGE
                    escape()
                }

                else -> {
                    literal(c)
                }
            }
        return atom + (quantifier() ?: "")
    }

    /** Reads a quantifier; "{" that starts none is an ordinary character. */
    private fun quantifier(): String? {
        val start = at
        val range =
            when {
                skip("*") -> "*"
                skip("+") -> "+"
                skip("?") -> "?"
                skip("{") -> countedRange()
                else -> null
            }
        if (range == null) {
            at = start
            return null
        }
        return if (skip("?")) "$range?" else range
    }

    private fun countedRange(): String? {
        val min = number() ?: return null
        val max =
            when {
                !skip(",") -> min
                peek() == '}' -> UNLIMITED
                else -> number() ?: return null
            }
        if (!skip("}")) return null
        if (min > max) fail("Numbers out of order")
        if (min > MAX_REPEAT || (max > MAX_REPEAT && max != UNLIMITED)) fail("Too many repeats")
        return if (max == UNLIMITED) "{$min,}" else "{$min,$max}"
    }

    private fun number(): Long? {
        val start = at
        var value = 0L
        while (at < source.length && isAsciiDigit(source[at])) {
            value = (value * 10 + (source[at++] - '0')).coerceAtMost(UNLIMITED)
        }
        return if (at == start) null else value
    }

    private fun group(): String {
        val open =
            when {
                skip("?:") -> {
                    "(?:"
                }

                skip("?=") -> {
                    "(?:(?="
                }

                skip("?!") -> {
                    "(?:(?!"
                }

                skip("?<") -> {
                    val name = groupName() ?: fail("Invalid group name")
                    if (groupNames.put(name, opened + 1) != null) fail("Group name used twice")
                    "("
                }

                peek() == '?' -> {
                    fail("Unknown group")
                }

                else -> {
                    "("
                }
            }
        val number = if (open == "(") ++opened else 0
        val content = alternatives()
        if (!skip(")")) fail("Missing )")
        if (number == 0) return if (open == "(?:") "$open$content)" else "$open$content))"
        closed.set(number)
        // The empty second group tells later whether the first one took part.
        return if (markGroups) "(?:($content)())" else "($content)"
    }

    /** Reads `name>` after "(?<" or "\k<". */
    private fun groupName(): String? {
        val out = StringBuilder()
        while (at < source.length) {
            var c = source[at++]
            if (c == '>') return out.toString().ifEmpty { null }
            if (c == '\\') c = (if (skip("u")) hex(4) else null) ?: return null
            val allowed =
                c == '$' || c == '_' || Character.isUnicodeIdentifierStart(c) ||
                    (out.isNotEmpty() && (Character.isUnicodeIdentifierPart(c) || c == '\u200c' || c == '\u200d'))
            if (!allowed) return null
            out.append(c)
        }
        return null
    }

    /** An escape outside a set, after the backslash. */
    private fun escape(): String {
        val c = peek() ?: fail("Backslash at the end")
        if (c in '1'..'9') {
            val start = at
            val number = number()!!
            if (number <= groupCount) return reference(number.toInt())
            at = start
        }
        if (c == 'k') {
            val start = at++
            if (skip("<")) {
                val name = groupName()
                if (name != null) return reference(groupNames[name] ?: 0)
            }
            at = start
        }
        return builtInSet(c)?.let(::set) ?: literal(escapedCharacter(inSet = false))
    }

    /** What a group found before. In JavaScript a group that did not take part matches nothing at all. */
    private fun reference(number: Int): String {
        usesReferences = true
        if (!closed[number]) return "(?:)"
        val group = 2 * number - 1
        val marker = 2 * number
        return "(?:\\$marker\\$group|(?!\\$marker))"
    }

    private fun builtInSet(c: Char): BitSet? {
        val set =
            when (c) {
                'd', 'D' -> DIGITS
                'w', 'W' -> WORD
                's', 'S' -> SPACE
                else -> return null
            }
        at++
        return if (c.isUpperCase()) complement(set) else set
    }

    /** The character an escape stands for; anything without a meaning stands for itself. */
    private fun escapedCharacter(inSet: Boolean): Char {
        val c = peek() ?: fail("Backslash at the end")
        if (c == 'c') {
            val control = source.getOrNull(at + 1)
            val valid = control != null && (isAsciiLetter(control) || (inSet && isJsWord(control)))
            // Otherwise the backslash itself is meant, and "c" follows as a character.
            if (!valid) return '\\'
            at += 2
            return (control.code and 31).toChar()
        }
        at++
        return when (c) {
            in '0'..'7' -> octal(c)
            'b' -> if (inSet) '\b' else c
            't' -> '\t'
            'n' -> '\n'
            'v' -> '\u000b'
            'f' -> '\u000c'
            'r' -> '\r'
            'x' -> hex(2) ?: c
            'u' -> hex(4) ?: c
            else -> c
        }
    }

    private fun octal(first: Char): Char {
        var value = first - '0'
        while (peek() in '0'..'7' && value * 8 + (source[at] - '0') <= 255) value = value * 8 + (source[at++] - '0')
        return value.toChar()
    }

    private operator fun CharRange.contains(c: Char?): Boolean = c != null && c >= first && c <= last

    private fun hex(length: Int): Char? {
        val digits = source.substring(at, (at + length).coerceAtMost(source.length))
        val isHex = digits.all { isAsciiDigit(it) || it in 'a'..'f' || it in 'A'..'F' }
        if (digits.length < length || !isHex) return null
        at += length
        return digits.toInt(16).toChar()
    }

    /** Reads a set after its "[". */
    private fun readSet(): BitSet {
        val negated = skip("^")
        val result = BitSet()
        while (!skip("]")) {
            val first = setMember()
            val isRange = peek() == '-' && at + 1 < source.length && source[at + 1] != ']'
            if (!isRange) {
                result.or(first.asSet())
                continue
            }
            at++
            val last = setMember()
            if (first is Member.One && last is Member.One) {
                if (first.c > last.c) fail("Range out of order")
                for (c in first.c..last.c) result.set(JsRegex.fold(c).code)
            } else {
                // "[\w-a]" is no range: the "-" is meant as a character.
                result.or(first.asSet())
                result.or(last.asSet())
                result.set('-'.code)
            }
        }
        return if (negated) complement(result) else result
    }

    private sealed interface Member {
        class One(
            val c: Char,
        ) : Member

        class Many(
            val set: BitSet,
        ) : Member

        fun asSet(): BitSet =
            when (this) {
                is One -> BitSet().apply { set(JsRegex.fold(c).code) }
                is Many -> set
            }
    }

    private fun setMember(): Member {
        val c = peek() ?: fail("Missing ]")
        at++
        if (c != '\\') return Member.One(c)
        val builtIn = peek()?.let(::builtInSet)
        return if (builtIn != null) Member.Many(builtIn) else Member.One(escapedCharacter(inSet = true))
    }

    /** How many groups the whole pattern has: a number up to that is a reference, otherwise a character. */
    private fun countGroups(): Int {
        var count = 0
        var inSet = false
        var i = 0
        while (i < source.length) {
            when (source[i]) {
                '\\' -> {
                    i++
                }

                '[' -> {
                    inSet = true
                }

                ']' -> {
                    inSet = false
                }

                '(' -> {
                    val named = source.startsWith("(?<", i)
                    if (!inSet && (named || source.getOrNull(i + 1) != '?')) count++
                }
            }
            i++
        }
        return count
    }

    companion object {
        private const val UNLIMITED = 0xFFFFFFFFL

        /** More than this the original refuses. */
        private const val MAX_REPEAT = 16_777_216L

        fun translate(source: String): String {
            val plain = JsRegexTranslator(source, markGroups = false)
            val pattern = plain.pattern()
            return if (plain.usesReferences) JsRegexTranslator(source, markGroups = true).pattern() else pattern
        }

        private val DIGITS = setOf(::isAsciiDigit)
        private val WORD = setOf(::isJsWord)
        private val SPACE = setOf(::isJsSpace)
        private val ANY_IN_LINE =
            set(complement(setOf { it == '\n' || it == '\r' || it == '\u2028' || it == '\u2029' }))
        private val WORD_EDGE = set(WORD).let { "(?:(?<=$it)(?!$it)|(?<!$it)(?=$it))" }
        private val NO_WORD_EDGE = set(WORD).let { "(?:(?<=$it)(?=$it)|(?<!$it)(?!$it))" }

        private fun setOf(contains: (Char) -> Boolean): BitSet {
            val result = BitSet()
            for (c in Char.MIN_VALUE..Char.MAX_VALUE) if (contains(c)) result.set(c.code)
            return result
        }

        private fun complement(set: BitSet): BitSet = (set.clone() as BitSet).apply { flip(0, Char.MAX_VALUE.code + 1) }

        private fun literal(c: Char): String = unit(JsRegex.fold(c).code)

        private fun unit(code: Int): String = "\\u" + code.toString(16).padStart(4, '0')

        /** A set as the engines write it. The texts searched hold no character beyond U+FFFF. */
        private fun set(set: BitSet): String {
            if (set.isEmpty) return "[^\\u0000-\\uffff]"
            val out = StringBuilder("[")
            var from = set.nextSetBit(0)
            while (from >= 0) {
                val to = set.nextClearBit(from) - 1
                out.append(unit(from))
                if (to > from) out.append('-').append(unit(to))
                from = set.nextSetBit(to + 1)
            }
            return out.append(']').toString()
        }
    }
}
