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
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Gives Android the rows of a widget's list. The rows come from storage, not from
 * memory, so the list still works after Android ended the app.
 */
class ArticleListService : RemoteViewsService() {
    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory = rowsOf(applicationContext, intent)

    internal fun rowsOf(
        context: Context,
        intent: Intent,
    ): RemoteViewsFactory =
        ArticleRowsFactory(
            context,
            intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID),
            intent.getIntExtra(EXTRA_PAGE, 0),
        )

    companion object {
        private const val EXTRA_PAGE = "page"
        private const val LARGE_TEXT = 1.3f
        private const val LINES_OF_LARGE_TEXT = 4

        private val loads = ConcurrentHashMap<Int, Int>()

        /** How often loading the rows of this widget has begun; see [WidgetUpdater]. */
        internal fun loadsOf(appWidgetId: Int): Int = loads[appWidgetId] ?: 0

        internal fun countLoad(appWidgetId: Int) {
            loads.merge(appWidgetId, 1, Int::plus)
        }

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
            // Two lines hold a title, but not one with the largest text of the phone.
            if (context.resources.configuration.fontScale > LARGE_TEXT) {
                views.setInt(R.id.article_title, "setMaxLines", LINES_OF_LARGE_TEXT)
            }
            // Also without a link: Android uses rows again while scrolling, and one that gets
            // nothing here would keep the link of the article it showed before.
            views.setOnClickFillInIntent(R.id.article, Intent().setData(row.link?.toUri()))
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
        // Counted before reading: a load that began before a change may still show the old articles.
        ArticleListService.countLoad(appWidgetId)
        try {
            val list = WidgetList.load(context, appWidgetId)
            rows = list.rows.slice(list.pages[list.pageNumber(page)])
        } catch (_: IOException) {
            // The storage cannot be read now; the rows from before stay.
        }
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
