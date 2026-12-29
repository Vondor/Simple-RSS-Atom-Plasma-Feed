// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.res.Resources
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FailedFeed
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent

// What the Plasma widget says about a list, from the same rules (contents/ui/main.qml).

/** The line under the search field. */
internal fun Resources.updatedLine(
    content: WidgetContent,
    times: ShownTimes,
): String {
    val updated = content.lastUpdated?.let { times.updated(it) } ?: getString(R.string.app_never)
    return when {
        content.feedCount == 0 -> getString(R.string.app_last_updated, getString(R.string.app_no_sources))
        !content.allFeedsFailed -> getString(R.string.app_last_updated, updated)
        content.articles.isEmpty() -> getString(R.string.app_all_failed)
        else -> getString(R.string.app_all_failed_showing, updated)
    }
}

/** "1 of 4 feeds could not be loaded.", or null when none failed. */
internal fun Resources.failedLine(content: WidgetContent): String? =
    content.failed.size
        .takeIf { it > 0 }
        ?.let { getQuantityString(R.plurals.app_failed, it, it, content.feedCount) }

/** Which feed failed and why. */
internal fun Resources.reason(failed: FailedFeed<LoadFailure>): String =
    when (val error = failed.error) {
        LoadFailure.NoAnswer -> getString(R.string.app_no_answer, failed.url)
        LoadFailure.NotAFeed -> getString(R.string.app_not_a_feed, failed.url)
        is LoadFailure.HttpStatus -> getString(R.string.app_http_status, failed.url, error.code)
        LoadFailure.NoConnection, null -> getString(R.string.app_no_connection, failed.url)
    }

/** What to call a widget in the app: its title, or else where its news come from. */
internal fun Resources.widgetName(
    title: String,
    feeds: List<String>,
): String = title.trim().ifEmpty { feedHosts(feeds) }.ifEmpty { getString(R.string.app_name) }

/** The feeds' servers, for example "news.example.org, garden.example.org". */
internal fun feedHosts(feeds: List<String>): String =
    feeds
        .map { url ->
            url
                .substringAfter("://")
                .takeWhile { it !in "/?#" }
                .substringAfterLast('@')
                .removePrefix("www.")
        }.filter { it.isNotBlank() }
        .distinct()
        .joinToString(", ")
