// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.Context
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.data.WidgetStore
import kotlinx.coroutines.runBlocking

/**
 * Where a widget gets what it shows. Called on a background thread, also in a
 * process that Android has just started for the widget, so an implementation
 * keeps nothing that only a screen could have set up. An [java.io.IOException]
 * leaves the widget as it is.
 */
fun interface ArticleSource {
    fun load(
        context: Context,
        appWidgetId: Int,
    ): WidgetContent
}

object WidgetArticles {
    /** The articles of the last good refresh. */
    val stored = ArticleSource { context, id -> runBlocking { WidgetStore.of(context).content(id) } }

    /** Only tests put another one here. */
    @Volatile
    var source: ArticleSource = stored
}
