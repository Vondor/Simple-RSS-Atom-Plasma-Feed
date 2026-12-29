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
    ): WidgetContent? {
        val urls = store.settings(widgetId).feedsToLoad
        val results = load(urls, noTitle)
        return store.storeRefresh(widgetId, urls, results, now())
    }
}
