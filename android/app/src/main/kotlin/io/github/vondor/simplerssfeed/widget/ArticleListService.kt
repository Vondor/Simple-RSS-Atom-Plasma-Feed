// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import androidx.core.net.toUri
import io.github.vondor.simplerssfeed.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * Gives Android the rows of a widget's list. The rows come from storage, not from
 * memory, so the list still works after Android ended the app.
 */
class ArticleListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ArticleRowsFactory(
            applicationContext,
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
            intent.getIntExtra(EXTRA_PAGE, 0),
        )

    companion object {
        private const val EXTRA_PAGE = "page"

        /** Counts how often rows were loaded; see [WidgetUpdater]. */
        internal val loads = AtomicInteger()

        internal fun intent(
            context: Context,
            appWidgetId: Int,
            page: Int,
        ): Intent =
            Intent(context, ArticleListService::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(EXTRA_PAGE, page)
                // Android tells lists apart by the address only, not by the extras.
                .setData("articles:$appWidgetId/$page".toUri())

        internal fun rowViews(
            context: Context,
            row: ArticleRow,
        ): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_article)
            views.setTextViewText(R.id.article_title, row.title)
            views.setTextViewText(R.id.article_details, row.details)
            if (row.link != null) {
                views.setOnClickFillInIntent(R.id.article, Intent().setData(row.link.toUri()))
            }
            return views
        }
    }
}

private class ArticleRowsFactory(
    private val context: Context,
    private val appWidgetId: Int,
    private val page: Int,
) : RemoteViewsService.RemoteViewsFactory {
    private var rows = emptyList<ArticleRow>()

    override fun onCreate() = Unit

    // Android calls this on a background thread before it asks for rows.
    override fun onDataSetChanged() {
        val list = WidgetList.load(context, appWidgetId)
        rows = list.rows.slice(list.pages[list.pageNumber(page)])
        ArticleListService.loads.incrementAndGet()
    }

    override fun onDestroy() {
        rows = emptyList()
    }

    override fun getCount(): Int = rows.size

    // The home screen may still ask for a row of the list before.
    override fun getViewAt(position: Int): RemoteViews =
        rows.getOrNull(position)?.let { ArticleListService.rowViews(context, it) }
            ?: RemoteViews(context.packageName, R.layout.widget_article)

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = false
}
