// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.FeedLoader
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent

/**
 * One refresh of one widget from beginning to end. When to refresh is up to
 * the caller, and so is cancelling a refresh that a newer one replaces: that
 * ends its connections and stores nothing.
 */
class WidgetRefresher(
    private val store: WidgetStore,
    private val load: suspend (urls: List<String>, noTitle: String) -> Map<String, FeedResult<LoadFailure>> =
        FeedLoader()::load,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /**
     * Loads all feeds of a widget, stores what came and returns what to show,
     * or null when the widget was removed in the meantime.
     *
     * @param noTitle the text for an article without a title
     */
    suspend fun refresh(
        widgetId: Int,
        noTitle: String,
    ): WidgetContent? = keep(widgetId, load(widgetId, noTitle))

    /** The first half of [refresh]: loads and stores nothing. */
    internal suspend fun load(
        widgetId: Int,
        noTitle: String,
    ): LoadedFeeds {
        val urls = store.settings(widgetId).feedsToLoad
        return LoadedFeeds(urls, load(urls, noTitle))
    }

    /** The second half of [refresh]. */
    internal suspend fun keep(
        widgetId: Int,
        loaded: LoadedFeeds,
    ): WidgetContent? = store.storeRefresh(widgetId, loaded.urls, loaded.results, now())
}

/** What loading a widget's feeds gave, one result for each of the [urls]. */
internal class LoadedFeeds(
    val urls: List<String>,
    val results: Map<String, FeedResult<LoadFailure>>,
) {
    /** Not one feed could be reached, so it is the phone's connection rather than the feeds. */
    val isPhoneOffline: Boolean
        get() =
            urls.isNotEmpty() &&
                results.values.all { it is FeedResult.Failed && it.error == LoadFailure.NoConnection }
}
