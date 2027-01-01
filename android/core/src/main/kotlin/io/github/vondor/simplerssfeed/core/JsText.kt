// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core

// The few JavaScript text rules on which the original feedparser.js relies and
// which differ from Kotlin's own functions.

/** What JavaScript's `\s` and `trim()` count as whitespace: also the no-break space and U+FEFF. */
internal fun isJsSpace(c: Char): Boolean =
    when (c) {
        in '\t'..'\r', ' ', '\u00a0', '\u1680', in '\u2000'..'\u200a' -> true
        '\u2028', '\u2029', '\u202f', '\u205f', '\u3000', '\ufeff' -> true
        else -> false
    }

/** JavaScript's `\w`: ASCII letters, digits and the underscore only. */
internal fun isJsWord(c: Char): Boolean = isAsciiLetter(c) || isAsciiDigit(c) || c == '_'

internal fun isAsciiLetter(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z'

internal fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

internal fun String.jsTrim(): String = trim(::isJsSpace)

/** Whether [prefix] (lower-case ASCII) is at [at], ignoring the case of ASCII letters only. */
internal fun String.hasAsciiIgnoreCase(
    prefix: String,
    at: Int,
): Boolean {
    if (at < 0 || at + prefix.length > length) return false
    return prefix.indices.all { i ->
        val c = this[at + i]
        (if (c in 'A'..'Z') c + 32 else c) == prefix[i]
    }
}

/**
 * Lower case as the original's engine does it: each character on its own, so a
 * Greek sigma at the end of a word stays the same letter as inside one.
 */
internal fun String.jsLowercase(): String {
    val out = StringBuilder(length)
    var i = 0
    while (i < length) {
        val cp = codePointAt(i)
        if (cp == 0x130) out.append("i\u0307") else out.appendCodePoint(Character.toLowerCase(cp))
        i += Character.charCount(cp)
    }
    return out.toString()
}
