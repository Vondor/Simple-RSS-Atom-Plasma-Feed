// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.list

import io.github.vondor.simplerssfeed.core.model.Article

/** What one feed answered in a refresh; [E] says why it failed. */
sealed interface FeedResult<out E> {
    data class Loaded(
        val articles: List<Article>,
    ) : FeedResult<Nothing>

    data class Failed<out E>(
        val error: E,
    ) : FeedResult<E>
}

/** A feed that gave no answer; [error] is null when nothing is known about it. */
data class FailedFeed<out E>(
    val url: String,
    val error: E?,
)

/**
 * One refresh combined with the articles kept from earlier ones.
 *
 * @property kept the articles to keep per address; a removed feed is not in it
 * @property articles the articles of all feeds, in the order of the addresses
 * @property answered how many feeds answered
 */
data class CombinedRefresh<out E>(
    val kept: Map<String, List<Article>>,
    val articles: List<Article>,
    val failed: List<FailedFeed<E>>,
    val answered: Int,
)

/**
 * Combines a refresh with the [previous] articles per address, so a feed that
 * fails keeps showing what it showed before (widget decision D-019). An address
 * without a result counts as failed.
 */
fun <E> combineResults(
    urls: List<String>,
    results: Map<String, FeedResult<E>>,
    previous: Map<String, List<Article>>,
): CombinedRefresh<E> {
    val kept = LinkedHashMap<String, List<Article>>()
    val articles = ArrayList<Article>()
    val failed = ArrayList<FailedFeed<E>>()
    var answered = 0
    for (url in urls) {
        when (val result = results[url]) {
            is FeedResult.Loaded -> {
                answered++
                kept[url] = result.articles
            }

            is FeedResult.Failed -> {
                failed += FailedFeed(url, result.error)
            }

            null -> {
                failed += FailedFeed(url, null)
            }
        }
        val shown = kept[url] ?: previous[url] ?: continue
        kept[url] = shown
        articles += shown
    }
    return CombinedRefresh(kept, articles, failed, answered)
}
