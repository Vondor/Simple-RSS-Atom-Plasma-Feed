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

    /** Longer titles and feed names are cut before they are stored; a widget shows two lines. */
    const val MAX_STORED_TEXT = 1_000
    private const val MAX_STORED_DATE = 200

    // No browser opens longer ones.
    private const val MAX_STORED_LINK = 8_000

    /**
     * Leaves out articles whose title or source matches a hidden pattern (an
     * invalid one is skipped), shows duplicates once and sorts newest first.
     * Articles without a date come last; equal dates keep their order.
     */
    fun merge(
        articles: List<Article>,
        hiddenPatterns: List<String>,
    ): List<Article> {
        val seen = HashSet<Any>()
        return visible(articles, hiddenPatterns)
            .filter { seen.add(identity(it)) }
            .sortedByDescending { it.time ?: 0L }
    }

    /**
     * The [articles] with endless texts cut, for storing. The hidden words still
     * count for the whole text: an article they match only in the part cut off
     * is left out here, because it could not be recognised later.
     */
    fun shortened(
        articles: List<Article>,
        hiddenPatterns: List<String>,
    ): List<Article> {
        val long = articles.filter { shortened(it) != it }
        if (long.isEmpty()) return articles
        val shown = visible(long, hiddenPatterns).toSet()
        return articles.mapNotNull { article ->
            shortened(article).takeIf { it == article || article in shown }
        }
    }

    private fun shortened(article: Article) =
        article.copy(
            title = cut(article.title, MAX_STORED_TEXT),
            source = cut(article.source, MAX_STORED_TEXT),
            rawDate = cut(article.rawDate, MAX_STORED_DATE),
            link = if (article.link.length > MAX_STORED_LINK) "" else article.link,
        )

    private fun cut(
        text: String,
        max: Int,
    ): String {
        if (text.length <= max) return text
        // Never between the two halves of one character.
        val end = if (text[max - 2].isHighSurrogate()) max - 2 else max - 1
        return text.substring(0, end) + "…"
    }

    /** The articles that no hidden pattern matches. */
    private fun visible(
        articles: List<Article>,
        hiddenPatterns: List<String>,
    ): List<Article> {
        val hidden = hiddenPatterns.filter { it.jsTrim() != "" }.mapNotNull(JsRegex::compile)
        if (hidden.isEmpty()) return articles
        val limit = SearchLimit()

        fun isHidden(text: String): Boolean {
            val folded = JsRegex.foldAll(text)
            return hidden.any { it.containsMatchIn(folded, limit) }
        }

        // All articles of a feed have the same source, so each is looked at once.
        val hiddenSources = HashMap<String, Boolean>()
        return articles.filterNot { hiddenSources.getOrPut(it.source) { isHidden(it.source) } || isHidden(it.title) }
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
