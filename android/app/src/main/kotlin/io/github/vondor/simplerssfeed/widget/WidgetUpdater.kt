// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.annotation.WorkerThread
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.language.Languages
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Shows the current articles in home screen widgets. */
object WidgetUpdater {
    /** Page and forms each widget has now. Empty after Android ended the app. */
    private val shown = ConcurrentHashMap<Int, Shown>()

    /** The refresh the user waits for, for each widget that has one. */
    private val refreshes = ConcurrentHashMap<Int, Any>()

    private data class Shown(
        val page: Int,
        val forms: WidgetForms,
    )

    /** Loads and shows [page] of one widget; a refresh starts again at the newest articles, page 0. */
    @WorkerThread
    fun update(
        context: Context,
        appWidgetId: Int,
        page: Int = 0,
    ) = synchronized(this) {
        // One after the other: an older picture never replaces a newer one, and
        // the large transfers of several widgets do not add up.
        show(Languages.texts(context), appWidgetId, page, onlyNewForms = false)
    }

    /** For another language: every widget again, on the page it shows. */
    @WorkerThread
    fun updateAll(context: Context) {
        // Null on the rare devices without home screen widgets.
        val manager: AppWidgetManager? = AppWidgetManager.getInstance(context)
        manager?.getAppWidgetIds(ComponentName(context, RssWidget::class.java))?.forEach { id ->
            try {
                update(context, id, shown[id]?.page ?: 0)
            } catch (_: IOException) {
                // The storage does not work now: this widget stays as it is.
            }
        }
    }

    /** For a new size of the widget. Most of them change nothing, as Android fits the views itself. */
    @WorkerThread
    fun resized(
        context: Context,
        appWidgetId: Int,
    ) = synchronized(this) {
        show(Languages.texts(context), appWidgetId, shown[appWidgetId]?.page ?: 0, onlyNewForms = true)
    }

    /** From the next [update] on the widget shows that a refresh runs, until [refresh] has ended. */
    internal fun refreshStarted(
        appWidgetId: Int,
        refresh: Any,
    ) {
        refreshes[appWidgetId] = refresh
    }

    /** False when [refresh] never started or a newer one has taken its place. */
    internal fun refreshEnded(
        appWidgetId: Int,
        refresh: Any,
    ): Boolean = refreshes.remove(appWidgetId, refresh)

    internal fun forget(appWidgetId: Int) {
        shown.remove(appWidgetId)
        refreshes.remove(appWidgetId)
    }

    private fun show(
        context: Context,
        appWidgetId: Int,
        wantedPage: Int,
        onlyNewForms: Boolean,
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val list = WidgetList.load(context, appWidgetId)
        val forms =
            WidgetForms.of(
                WidgetSizes.of(manager.getAppWidgetOptions(appWidgetId)),
                context.resources.configuration.fontScale,
                WidgetRoom(context, list.content, hasPages = list.pages.size > 1),
            )
        if (onlyNewForms && shown[appWidgetId]?.forms == forms) return
        val page = list.pageNumber(wantedPage)
        val frame = WidgetFrame(context, appWidgetId, list, page, refreshing = refreshes.containsKey(appWidgetId))
        val loadsBefore = ArticleListService.loadsOf(appWidgetId)
        manager.updateAppWidget(appWidgetId, frame.views(forms))
        shown[appWidgetId] = Shown(page, forms)
        // Where no rows of this widget were loaded, the home screen still holds the old ones
        // and must be told. Never where they came with the update: see WidgetFrame.addRows.
        if (!WidgetPages.sendsAllRowsAtOnce && ArticleListService.loadsOf(appWidgetId) == loadsBefore) {
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_list)
        }
    }
}
