// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.WorkerThread
import io.github.vondor.simplerssfeed.R

/** Shows the current articles in home screen widgets. */
object WidgetUpdater {
    /** Loads and shows [page] of one widget; a refresh starts again at the newest articles, page 0. */
    @WorkerThread
    fun update(
        context: Context,
        appWidgetId: Int,
        page: Int = 0,
    ) = synchronized(this) {
        // One after the other: an older picture never replaces a newer one, and
        // the large transfers of several widgets do not add up.
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val views = frame(app, appWidgetId, page)
        val loadsBefore = ArticleListService.loadsOf(appWidgetId)
        manager.updateAppWidget(appWidgetId, views)
        // Newer Android versions load the rows during the update. Where none of this
        // widget were loaded, the home screen still holds the old ones and must be told.
        if (ArticleListService.loadsOf(appWidgetId) == loadsBefore) {
            @Suppress("DEPRECATION")
            manager.notifyAppWidgetViewDataChanged(appWidgetId, R.id.widget_list)
        }
    }

    private fun frame(
        context: Context,
        appWidgetId: Int,
        wantedPage: Int,
    ): RemoteViews {
        val list = WidgetList.load(context, appWidgetId)
        val page = list.pageNumber(wantedPage)
        // The same layout under two names: with the other name Android builds the
        // list anew, so the next page starts at its top and not where the last one ended.
        val layout = if (page % 2 == 0) R.layout.widget else R.layout.widget_other_page
        val views = RemoteViews(context.packageName, layout)

        views.setTextViewText(R.id.widget_title, list.content.title)
        views.setViewVisibility(R.id.widget_title, visibleIf(list.content.title.isNotEmpty()))
        views.setOnClickPendingIntent(R.id.widget_refresh, RssWidget.refresh(context, appWidgetId))
        views.setViewVisibility(R.id.widget_empty, visibleIf(list.rows.isEmpty()))
        views.setViewVisibility(R.id.widget_list, visibleIf(list.rows.isNotEmpty()))
        // The newer way sends all rows at once on every Android version from 12 on; see WidgetPages.
        @Suppress("DEPRECATION")
        views.setRemoteAdapter(R.id.widget_list, ArticleListService.intent(context, appWidgetId, page))
        views.setPendingIntentTemplate(R.id.widget_list, openArticle(context))

        views.setViewVisibility(R.id.widget_pages, visibleIf(list.pages.size > 1))
        if (list.pages.size > 1) {
            val shown = list.pages[page]
            views.setTextViewText(
                R.id.widget_range,
                context.getString(R.string.widget_range, shown.first + 1, shown.last + 1, list.rows.size),
            )
            showPageButton(context, views, R.id.widget_newer, appWidgetId, (page - 1).takeIf { it >= 0 })
            showPageButton(context, views, R.id.widget_older, appWidgetId, (page + 1).takeIf { it < list.pages.size })
        }
        return views
    }

    private fun showPageButton(
        context: Context,
        views: RemoteViews,
        button: Int,
        appWidgetId: Int,
        page: Int?,
    ) {
        views.setViewVisibility(button, if (page == null) View.INVISIBLE else View.VISIBLE)
        if (page != null) views.setOnClickPendingIntent(button, RssWidget.showPage(context, appWidgetId, page))
    }

    /** Opened with the address of the tapped row, which Android fills in; that needs a changeable intent. */
    private fun openArticle(context: Context): PendingIntent {
        val changeable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        return PendingIntent.getActivity(
            context,
            0,
            Intent(context, OpenArticleActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or changeable,
        )
    }

    private fun visibleIf(condition: Boolean) = if (condition) View.VISIBLE else View.GONE
}
