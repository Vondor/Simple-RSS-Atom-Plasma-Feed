// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.refresh

import io.github.vondor.simplerssfeed.core.list.ArticleList
import io.github.vondor.simplerssfeed.core.list.FailedFeed
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.list.combineResults
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure

/** The last good articles of one feed and when they came, in milliseconds since the epoch. */
data class KeptFeed(
    val articles: List<Article>,
    val loadedAt: Long,
)

/**
 * What a widget remembers from its refreshes.
 *
 * @property lastUpdated the last refresh in which at least one feed answered
 * @property failed the feeds that failed in the last refresh
 */
data class WidgetState(
    val kept: Map<String, KeptFeed> = emptyMap(),
    val lastUpdated: Long? = null,
    val failed: List<FailedFeed<LoadFailure>> = emptyList(),
) {
    /** This state after a refresh of [urls] that ended at [now]. Without addresses all is forgotten. */
    fun after(
        urls: List<String>,
        results: Map<String, FeedResult<LoadFailure>>,
        now: Long,
    ): WidgetState {
        if (urls.isEmpty()) return WidgetState()
        val combined = combineResults(urls, results, kept.mapValues { it.value.articles })
        return WidgetState(
            kept =
                combined.kept.mapValues { (url, articles) ->
                    val before = kept[url]
                    if (results[url] is FeedResult.Loaded || before == null) KeptFeed(articles, now) else before
                },
            lastUpdated = if (combined.answered > 0) now else lastUpdated,
            failed = combined.failed,
        )
    }

    /** This state without the feeds that are not in [urls] any more. */
    fun only(urls: List<String>): WidgetState =
        if (urls.isEmpty()) {
            WidgetState()
        } else {
            copy(kept = kept.filterKeys { it in urls }, failed = failed.filter { it.url in urls })
        }
}

/**
 * What a widget shows.
 *
 * @property title empty when none is set
 * @property articles ready to show: hidden ones and duplicates left out, newest first
 * @property lastUpdated null before the first feed has answered
 * @property showSearch whether the home screen widget has a search field
 */
data class WidgetContent(
    val title: String,
    val articles: List<Article>,
    val lastUpdated: Long?,
    val failed: List<FailedFeed<LoadFailure>>,
    val feedCount: Int,
    val showSearch: Boolean = true,
) {
    /** In the last refresh no feed answered: the articles are from [lastUpdated]. */
    val allFeedsFailed: Boolean get() = feedCount > 0 && failed.size == feedCount

    companion object {
        /** Worked out anew each time, so a changed setting acts at once and not only after a refresh. */
        fun of(
            settings: WidgetSettings,
            state: WidgetState,
        ): WidgetContent {
            val urls = settings.feedsToLoad
            val current = state.only(urls)
            return WidgetContent(
                title = settings.title.trim(),
                articles =
                    ArticleList.merge(
                        urls.flatMap { current.kept[it]?.articles.orEmpty() },
                        settings.hiddenPatterns,
                    ),
                lastUpdated = current.lastUpdated,
                failed = current.failed,
                feedCount = urls.size,
                showSearch = settings.showSearch,
            )
        }
    }
}
