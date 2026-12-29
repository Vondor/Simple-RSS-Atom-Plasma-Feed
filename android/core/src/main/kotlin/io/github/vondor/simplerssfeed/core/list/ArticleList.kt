// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.list

import io.github.vondor.simplerssfeed.core.input.JsRegex
import io.github.vondor.simplerssfeed.core.jsLowercase
import io.github.vondor.simplerssfeed.core.jsTrim
import io.github.vondor.simplerssfeed.core.model.Article

/** Builds the list shown from the articles of all feeds. */
object ArticleList {
    /**
     * Leaves out articles whose title or source matches a hidden pattern (an
     * invalid one is skipped), shows duplicates once and sorts newest first.
     * Articles without a date come last; equal dates keep their order.
     */
    fun merge(
        articles: List<Article>,
        hiddenPatterns: List<String>,
    ): List<Article> {
        val hidden = hiddenPatterns.filter { it.jsTrim() != "" }.mapNotNull(JsRegex::compile)
        val seen = HashSet<String>()
        return articles
            .filterNot { article ->
                hidden.any { it.containsMatchIn(article.title) || it.containsMatchIn(article.source) }
            }.filter { seen.add(it.link.ifEmpty { it.source + "|" + it.title }) }
            .sortedByDescending { it.time ?: 0L }
    }

    /**
     * The articles holding [query] in title or source, whatever the case. The
     * query is plain text, never a pattern; an empty one finds all.
     */
    fun search(
        articles: List<Article>,
        query: String,
    ): List<Article> {
        val wanted = query.jsTrim().jsLowercase()
        if (wanted == "") return articles
        return articles.filter { wanted in it.title.jsLowercase() || wanted in it.source.jsLowercase() }
    }
}
