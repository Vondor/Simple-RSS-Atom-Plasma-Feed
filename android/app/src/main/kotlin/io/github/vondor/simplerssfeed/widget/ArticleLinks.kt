// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

/** Which addresses of a feed may be opened: only web pages (AGENTS.md, hard rule 5). */
internal object ArticleLinks {
    // Web servers rarely accept longer addresses, and a widget cannot send endless ones.
    private const val MAX_LENGTH = 8_000
    private const val NOT_IN_ADDRESS = "\"<>\\^`{|}"

    // The host has to be plain: apps disagree on where one with a backslash in it ends.
    private val web = Regex("https?://([^/?#]+).*", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    /**
     * The address to open, or null when it is no web page. Characters that may
     * not stand in an address, such as a space or a backslash, become %XX, as in
     * the Plasma widget; what is encoded already stays.
     */
    fun toOpen(link: String): String? {
        if (link.length > MAX_LENGTH) return null
        val host = web.matchEntire(link)?.groupValues?.get(1) ?: return null
        if (host.any(::mustBeEncoded)) return null
        return link
            .asIterable()
            .joinToString("") { if (mustBeEncoded(it)) encoded(it) else it.toString() }
            .takeIf { it.length <= MAX_LENGTH }
    }

    private fun mustBeEncoded(c: Char) = c.isWhitespace() || c.isISOControl() || c in NOT_IN_ADDRESS

    private fun encoded(c: Char) = c.toString().toByteArray().joinToString("") { "%%%02X".format(it) }
}
