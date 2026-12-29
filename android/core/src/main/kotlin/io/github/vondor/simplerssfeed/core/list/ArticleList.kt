// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.list

import io.github.vondor.simplerssfeed.core.input.JsRegex
import io.github.vondor.simplerssfeed.core.input.SearchLimit
import io.github.vondor.simplerssfeed.core.jsLowercase
import io.github.vondor.simplerssfeed.core.jsTrim
import io.github.vondor.simplerssfeed.core.model.Article

/** Builds the list shown from the articles of all feeds. */
object ArticleList {
    private const val LONGEST_JOINED = 10_000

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
        val limit = SearchLimit()

        fun isHidden(text: String): Boolean {
            val folded = JsRegex.foldAll(text)
            return hidden.any { it.containsMatchIn(folded, limit) }
        }

        // All articles of a feed have the same source, so each is looked at once.
        val hiddenSources = HashMap<String, Boolean>()
        val seen = HashSet<Any>()
        return articles
            .filterNot {
                hidden.isNotEmpty() &&
                    (hiddenSources.getOrPut(it.source) { isHidden(it.source) } || isHidden(it.title))
            }.filter { seen.add(identity(it)) }
            .sortedByDescending { it.time ?: 0L }
    }

    /**
     * What makes two articles the same: the link, otherwise source and title.
     * These are joined as in the original, but not when they are very long, as
     * each article would then hold a copy of its feed's title.
     */
    private fun identity(article: Article): Any =
        when {
            article.link != "" -> article.link
            article.source.length + article.title.length > LONGEST_JOINED -> article.source to article.title
            else -> article.source + "|" + article.title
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
        val foundSources = HashMap<String, Boolean>()
        return articles.filter {
            foundSources.getOrPut(it.source) { wanted in it.source.jsLowercase() } || wanted in it.title.jsLowercase()
        }
    }
}
