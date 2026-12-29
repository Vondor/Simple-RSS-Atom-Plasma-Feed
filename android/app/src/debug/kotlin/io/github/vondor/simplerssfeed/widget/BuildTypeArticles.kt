// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import io.github.vondor.simplerssfeed.core.model.Article

/** Invented articles with long titles, for debug builds and tests only. */
object TestArticles {
    const val TITLE = "Morning news"
    private const val NEWEST = 1_798_520_000_000L
    private const val MINUTE = 60_000L
    private val sources = listOf("Example Daily", "Garden Notes", "Kitchen Letter", "Weather Weekly")

    fun source(count: Int): ArticleSource {
        val content = WidgetContent(TITLE, list(count))
        return ArticleSource { _, _ -> content }
    }

    fun list(count: Int): List<Article> =
        List(count) { index ->
            val number = index + 1
            Article(
                title =
                    "Article $number of $count: the city library opens on Sundays from January, " +
                        "with longer hours, more seats and a new reading room for everyone",
                source = sources[index % sources.size],
                time = NEWEST - index * 7 * MINUTE,
                rawDate = "",
                link = "https://news.example.org/2026/12/city-library-opens-on-sundays-from-january/article-$number",
            )
        }
}

/** 2,000 articles, as many as 20 feeds with 100 each, to try the widget by hand. */
internal val buildTypeArticles = TestArticles.source(2_000)
