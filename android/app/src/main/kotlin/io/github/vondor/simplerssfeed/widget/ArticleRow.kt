// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import io.github.vondor.simplerssfeed.core.model.Article

/** One line pair of the widget, cut to what a widget can show. */
internal data class ArticleRow(
    val title: String,
    val details: String,
    /** The address to open, or null when the feed gives none that may be opened. */
    val link: String?,
) {
    /**
     * At least as many bytes as Android needs to send this row. [OVERHEAD] is
     * what a row needs besides its texts; LongListTest checks on a phone that
     * no row of a full page is lost.
     */
    val bytes: Int
        get() = OVERHEAD + utf8Size(title) + utf8Size(details) + utf8Size(link.orEmpty())

    companion object {
        const val OVERHEAD = 300

        // More than two lines on a tablet hold; the rest would only cost room.
        private const val MAX_TITLE = 300
        private const val MAX_DETAILS = 120

        fun of(
            article: Article,
            date: String,
        ) = ArticleRow(
            title = shorten(article.title, MAX_TITLE),
            details = shorten(listOf(article.source, date).filter { it.isNotEmpty() }.joinToString(" - "), MAX_DETAILS),
            link = article.link.takeIf(ArticleLinks::mayOpen),
        )

        private fun shorten(
            text: String,
            max: Int,
        ): String {
            if (text.length <= max) return text
            // Never between the two halves of one character.
            val end = if (text[max - 2].isHighSurrogate()) max - 2 else max - 1
            return text.substring(0, end) + "…"
        }

        private fun utf8Size(text: String): Int = text.toByteArray().size
    }
}
