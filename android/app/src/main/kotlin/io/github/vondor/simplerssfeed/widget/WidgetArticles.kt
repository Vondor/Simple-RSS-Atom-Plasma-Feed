// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.Context
import io.github.vondor.simplerssfeed.core.model.Article

/** What one home screen widget shows: its title ("" for none) and its articles, newest first. */
data class WidgetContent(
    val title: String,
    val articles: List<Article>,
)

/**
 * Where a widget gets its articles from. Called on a background thread, also in
 * a process that Android has just started for the widget, so an implementation
 * reads what is stored and keeps nothing that only a screen could have set up.
 */
fun interface ArticleSource {
    fun load(
        context: Context,
        appWidgetId: Int,
    ): WidgetContent
}

/** The place where the storage of feeds plugs in. */
object WidgetArticles {
    /** Until storage exists: nothing in a release, test articles in a debug build. */
    @Volatile
    var source: ArticleSource = buildTypeArticles
}
