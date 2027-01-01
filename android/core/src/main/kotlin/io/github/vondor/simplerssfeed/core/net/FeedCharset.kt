// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import java.io.BufferedInputStream
import java.io.InputStream
import java.io.Reader
import java.nio.charset.Charset

/** Finds out how a feed's bytes become text. */
internal object FeedCharset {
    /** The XML declaration has to be at the very start, so it is in here. */
    private const val HEAD = 1024

    private val HEADER = Regex("""(?i)[;\s]charset\s*=\s*["']?([^"';\s]+)""")
    private val DECLARATION = Regex("""^\s*<\?xml\s[^>]*?encoding\s*=\s*["']([^"'>]+)["']""")

    /**
     * Reads [input] in the character set the server names, otherwise by the
     * byte order mark, otherwise as the XML declaration says, otherwise UTF-8.
     * Unknown names are passed over. The mark itself is not part of the text.
     */
    fun reader(
        input: InputStream,
        contentType: String?,
    ): Reader {
        val bytes = BufferedInputStream(input)
        bytes.mark(HEAD)
        val head = ByteArray(HEAD)
        var length = 0
        while (length < HEAD) {
            val count = bytes.read(head, length, HEAD - length)
            if (count < 0) break
            length += count
        }
        bytes.reset()
        val start = head.copyOf(length)
        val charset =
            contentType?.let { named(HEADER.find(it)) }
                ?: byStart(start)
                ?: named(DECLARATION.find(String(start, Charsets.ISO_8859_1)))?.takeUnless(::isWide)
                ?: Charsets.UTF_8
        val reader = bytes.reader(charset).buffered()
        reader.mark(1)
        if (reader.read() != 0xFEFF) reader.reset()
        return reader
    }

    /** By the byte order mark, or by how "<" looks in UTF-16. */
    private fun byStart(start: ByteArray): Charset? {
        fun startsWith(vararg wanted: Int) =
            start.size >= wanted.size && wanted.indices.all { start[it].toInt() and 0xff == wanted[it] }
        return when {
            startsWith(0xEF, 0xBB, 0xBF) -> Charsets.UTF_8
            startsWith(0xFF, 0xFE) || startsWith('<'.code, 0) -> Charsets.UTF_16LE
            startsWith(0xFE, 0xFF) || startsWith(0, '<'.code) -> Charsets.UTF_16BE
            else -> null
        }
    }

    private fun named(match: MatchResult?): Charset? =
        try {
            match?.let { Charset.forName(it.groupValues[1]) }
        } catch (_: IllegalArgumentException) {
            null
        }

    /** A declaration that could be read byte by byte is not in UTF-16 or UTF-32, whatever it says. */
    private fun isWide(charset: Charset): Boolean =
        charset.name().startsWith("UTF-16") || charset.name().startsWith("UTF-32")
}
