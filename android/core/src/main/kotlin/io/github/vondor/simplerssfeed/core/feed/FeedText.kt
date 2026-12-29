// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.feed

import io.github.vondor.simplerssfeed.core.isAsciiDigit
import io.github.vondor.simplerssfeed.core.isAsciiLetter
import io.github.vondor.simplerssfeed.core.isJsSpace
import io.github.vondor.simplerssfeed.core.jsTrim

/** Turns feed markup into plain text. Every function reads its text once from start to end. */
internal object FeedText {
    private const val CDATA_START = "<![CDATA["
    private const val CDATA_END = "]]>"

    // XML itself only defines the first five; the rest come from HTML and appear in feeds anyway.
    private val NAMED_ENTITIES =
        mapOf(
            "amp" to "&",
            "lt" to "<",
            "gt" to ">",
            "quot" to "\"",
            "apos" to "'",
            "nbsp" to " ",
            "mdash" to "\u2014",
            "ndash" to "\u2013",
            "hellip" to "\u2026",
            "rsquo" to "\u2019",
            "lsquo" to "\u2018",
            "rdquo" to "\u201d",
            "ldquo" to "\u201c",
        )

    /**
     * The content of an element as text to show: tags removed, entities decoded
     * once, whitespace collapsed. CDATA sections are cut out first, so a "<"
     * inside one never swallows the text around it.
     */
    fun stripTags(html: String): String {
        val out = StringBuilder()
        var last = 0
        while (last < html.length) {
            val open = html.indexOf(CDATA_START, last)
            if (open < 0) break
            out.append(decodeEntities(removeTags(html.substring(last, open))))
            val from = open + CDATA_START.length
            val close = html.indexOf(CDATA_END, from)
            out.append(decodeEntities(removeTags(html.substring(from, if (close < 0) html.length else close))))
            last = if (close < 0) html.length else close + CDATA_END.length
        }
        out.append(decodeEntities(removeTags(html.substring(last))))
        return collapseSpaces(out)
    }

    /** The text of an attribute value: entities decoded, whitespace around it removed. */
    fun attributeText(value: String): String = decodeEntities(value).jsTrim()

    /**
     * Decodes character references in one pass, so a decoded "&" never starts a
     * second reference. An unknown name or invalid number stays as written.
     */
    fun decodeEntities(text: String): String {
        var amp = text.indexOf('&')
        if (amp < 0) return text
        val out = StringBuilder(text.length)
        var copied = 0
        while (amp >= 0) {
            val end = referenceEnd(text, amp)
            val decoded = if (end < 0) null else decodeReference(text.substring(amp + 1, end))
            if (decoded != null) {
                out.append(text, copied, amp).append(decoded)
                copied = end + 1
            }
            amp = text.indexOf('&', if (end < 0) amp + 1 else end + 1)
        }
        return out.append(text, copied, text.length).toString()
    }

    /** The index of the ";" that ends the reference starting at [amp], or -1. */
    private fun referenceEnd(
        text: String,
        amp: Int,
    ): Int {
        var i = amp + 1
        val allowed: (Char) -> Boolean =
            when {
                text.getOrNull(i) != '#' -> {
                    ::isAsciiLetter
                }

                text.getOrNull(i + 1) == 'x' || text.getOrNull(i + 1) == 'X' -> {
                    i += 2
                    ::isHexDigit
                }

                else -> {
                    i += 1
                    ::isAsciiDigit
                }
            }
        val first = i
        while (i < text.length && allowed(text[i])) i++
        return if (i > first && i < text.length && text[i] == ';') i else -1
    }

    private fun decodeReference(body: String): String? {
        if (body[0] != '#') return NAMED_ENTITIES[body]
        val hex = body[1] == 'x' || body[1] == 'X'
        val digits = body.substring(if (hex) 2 else 1).trimStart('0')
        if (digits.isEmpty() || digits.length > 7) return null
        val code = digits.toInt(if (hex) 16 else 10)
        if (code > 0x10FFFF || code in 0xD800..0xDFFF) return null
        return StringBuilder().appendCodePoint(code).toString()
    }

    /**
     * Removes comments, and tags that start like a real tag ("<b>", "</b>").
     * A "<" followed by a space or digit is text ("3 < 5").
     */
    private fun removeTags(text: String): String {
        if (text.indexOf('<') < 0) return text
        val withoutComments = cut(text, "<!--", "-->") { true }
        return cut(withoutComments, "<", ">") { after ->
            val letter = if (withoutComments.getOrNull(after) == '/') after + 1 else after
            letter < withoutComments.length && isAsciiLetter(withoutComments[letter])
        }
    }

    /** Leaves out everything from [open] to [close], or to the end when [close] is missing. */
    private inline fun cut(
        text: String,
        open: String,
        close: String,
        applies: (Int) -> Boolean,
    ): String {
        val out = StringBuilder(text.length)
        var copied = 0
        var at = text.indexOf(open)
        while (at >= 0) {
            val after = at + open.length
            if (applies(after)) {
                out.append(text, copied, at)
                val end = text.indexOf(close, after)
                copied = if (end < 0) text.length else end + close.length
                at = text.indexOf(open, copied)
            } else {
                at = text.indexOf(open, after)
            }
        }
        return out.append(text, copied, text.length).toString()
    }

    private fun collapseSpaces(text: CharSequence): String {
        val out = StringBuilder(text.length)
        var gap = false
        for (c in text) {
            if (isJsSpace(c)) {
                gap = true
            } else {
                if (gap && out.isNotEmpty()) out.append(' ')
                gap = false
                out.append(c)
            }
        }
        return out.toString()
    }

    private fun isHexDigit(c: Char): Boolean = isAsciiDigit(c) || c in 'a'..'f' || c in 'A'..'F'
}
