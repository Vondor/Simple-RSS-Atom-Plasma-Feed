// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

/** Which addresses of a feed may be opened: only web pages (AGENTS.md, hard rule 5). */
internal object ArticleLinks {
    // Web servers rarely accept longer addresses, and a widget cannot send endless ones.
    private const val MAX_LENGTH = 8_000
    private val web = Regex("https?://[^/?#\\s\\\\][^\\s\\\\]*", RegexOption.IGNORE_CASE)

    fun mayOpen(link: String): Boolean = link.length <= MAX_LENGTH && web.matches(link)
}
