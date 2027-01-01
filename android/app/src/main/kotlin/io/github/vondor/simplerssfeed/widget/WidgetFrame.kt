// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.ui.AppIntents
import io.github.vondor.simplerssfeed.ui.ShownTimes
import io.github.vondor.simplerssfeed.ui.failedLine
import io.github.vondor.simplerssfeed.ui.updatedLine

/**
 * Builds what the home screen shows of one widget, apart from the articles:
 * those come from [ArticleListService] up to Android 14. Every text is set here, also those that never
 * change: the home screen would read them in the phone's language, not in the app's.
 *
 * @param context has the texts in the app's language
 * @param refreshing whether the user waits for a refresh
 */
internal class WidgetFrame(
    private val context: Context,
    private val appWidgetId: Int,
    private val list: WidgetList,
    private val page: Int,
    private val refreshing: Boolean,
) {
    private val content = list.content

    fun views(forms: WidgetForms): RemoteViews =
        if (forms.portrait == forms.landscape) {
            views(forms.portrait)
        } else {
            RemoteViews(views(forms.landscape), views(forms.portrait))
        }

    private fun views(shape: WidgetShape): RemoteViews = if (shape.form.isIcon) icon(shape.form) else list(shape)

    private fun icon(form: WidgetForm): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_small)
        views.setTextViewText(R.id.widget_small_title, content.title)
        views.setViewVisibility(
            R.id.widget_small_title,
            visibleIf(form == WidgetForm.ICON && content.title.isNotEmpty()),
        )
        // As in the Plasma widget: a widget without a title is called like the app.
        val name = content.title.ifEmpty { context.getString(R.string.app_name) }
        views.setContentDescription(R.id.widget_small, name)
        views.setOnClickPendingIntent(R.id.widget_small, open(AppIntents.list(context, appWidgetId)))
        return views
    }

    private fun list(shape: WidgetShape): RemoteViews {
        val form = shape.form
        // The same layout under three names: with another name Android builds the list
        // anew, so a page starts at its top and not where the one before ended. The first
        // page has a name of its own, as a refresh leads to it from every other page.
        val layout =
            when {
                page == 0 -> R.layout.widget
                page % 2 == 1 -> R.layout.widget_odd_page
                else -> R.layout.widget_even_page
            }
        val views = RemoteViews(context.packageName, layout)

        val hasSearch = content.showSearch && form == WidgetForm.LIST
        views.removeAllViews(R.id.widget_beside)
        views.removeAllViews(R.id.widget_below)
        val isShort = form.hasOneLine
        val parts = listOfNotNull(title(shape), search().takeIf { hasSearch }, updated(isShort))
        val shown = if (isShort) listOf(failure(short = true) ?: parts[0]) else parts
        shown.forEachIndexed { index, part ->
            views.addView(if (index == 0) R.id.widget_beside else R.id.widget_below, part)
        }
        // The field has a frame, which would touch the widget's round corners.
        val top = if (content.title.isEmpty() && hasSearch) R.dimen.widget_top_field else R.dimen.widget_top
        views.setViewPadding(android.R.id.background, 0, context.resources.getDimensionPixelSize(top), 0, 0)
        views.setViewVisibility(R.id.widget_refresh, visibleIf(!refreshing))
        views.setViewVisibility(R.id.widget_refreshing, visibleIf(refreshing))
        views.setContentDescription(R.id.widget_refresh, context.getString(R.string.app_refresh))
        views.setContentDescription(R.id.widget_refreshing, context.getString(R.string.app_refreshing))
        views.setContentDescription(R.id.widget_settings, context.getString(R.string.app_settings))
        views.setOnClickPendingIntent(R.id.widget_refresh, RssWidget.refresh(context, appWidgetId))
        views.setOnClickPendingIntent(R.id.widget_settings, open(AppIntents.settings(context, appWidgetId)))

        views.setViewVisibility(R.id.widget_empty, visibleIf(list.rows.isEmpty()))
        views.setTextViewText(R.id.widget_empty, context.getString(emptyText()))
        views.setViewVisibility(R.id.widget_list, visibleIf(list.rows.isNotEmpty()))
        addRows(views)
        views.setPendingIntentTemplate(R.id.widget_list, openArticle())
        // Whoever is on a later page keeps the way back.
        showPages(views, hasRoom = form != WidgetForm.ONE_PAGE_LIST || page > 0)
        return views
    }

    /**
     * From Android 15 on the rows travel in the update itself. Android would send
     * them at once anyway (see [WidgetPages]), but would first ask [ArticleListService]
     * for them. Since the second edition of Android 16 it does that after the update has
     * returned and without reading them anew; telling it to, as [WidgetUpdater] does on
     * older versions, brings back the whole widget from before, with its old time.
     */
    private fun addRows(views: RemoteViews) {
        if (WidgetPages.sendsAllRowsAtOnce) {
            val items =
                RemoteViews.RemoteCollectionItems
                    .Builder()
                    .setHasStableIds(false)
                    .setViewTypeCount(1)
            list.rows.slice(list.pages[page]).forEachIndexed { index, row ->
                items.addItem(index.toLong(), ArticleListService.rowViews(context, row))
            }
            views.setRemoteAdapter(R.id.widget_list, items.build())
        } else {
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, ArticleListService.intent(context, appWidgetId, page))
        }
    }

    private fun title(shape: WidgetShape): RemoteViews? =
        content.title.takeIf { it.isNotEmpty() }?.let { title ->
            part(R.layout.widget_title).apply {
                setTextViewText(R.id.widget_title, title)
                setInt(R.id.widget_title, "setMaxLines", if (shape.form.hasOneLine) 1 else shape.titleLines)
            }
        }

    private fun search(): RemoteViews =
        part(R.layout.widget_search).apply {
            setTextViewText(R.id.widget_search, context.getString(R.string.app_search))
            setOnClickPendingIntent(R.id.widget_search, open(AppIntents.list(context, appWidgetId, search = true)))
        }

    /** When the articles came and, below it, how many feeds failed. */
    private fun updated(short: Boolean): RemoteViews =
        (failure() ?: part(R.layout.widget_updated)).apply {
            setTextViewText(R.id.widget_updated, context.resources.updatedLine(content, ShownTimes(context)))
            setViewVisibility(R.id.widget_updated, View.VISIBLE)
            if (short) setInt(R.id.widget_updated, "setMaxLines", WidgetRoom.smallLines(context))
        }

    /** Only how many feeds failed; null when none did. */
    private fun failure(short: Boolean = false): RemoteViews? =
        context.resources.failedLine(content)?.let { failed ->
            part(R.layout.widget_failed).apply {
                setTextViewText(R.id.widget_failed_line, failed)
                if (short) setInt(R.id.widget_failed_line, "setMaxLines", WidgetRoom.smallLines(context))
                setOnClickPendingIntent(R.id.widget_failed, open(FailuresActivity.intent(context, appWidgetId)))
            }
        }

    /** A new widget has nothing to complain about until its feeds were loaded for the first time, which begins at once. */
    private fun emptyText(): Int {
        val isFirst = content.feedCount > 0 && content.lastUpdated == null && content.failed.isEmpty()
        return if (isFirst) R.string.refreshing else R.string.app_no_articles
    }

    private fun showPages(
        views: RemoteViews,
        hasRoom: Boolean,
    ) {
        val isShown = list.pages.size > 1 && hasRoom
        views.setViewVisibility(R.id.widget_pages, visibleIf(isShown))
        if (!isShown) return
        val shown = list.pages[page]
        views.setTextViewText(
            R.id.widget_range,
            context.getString(R.string.widget_range, shown.first + 1, shown.last + 1, list.rows.size),
        )
        views.setTextViewText(R.id.widget_newer, context.getString(R.string.widget_newer))
        views.setTextViewText(R.id.widget_older, context.getString(R.string.widget_older))
        showPageButton(views, R.id.widget_newer, (page - 1).takeIf { it >= 0 })
        showPageButton(views, R.id.widget_older, (page + 1).takeIf { it < list.pages.size })
    }

    private fun showPageButton(
        views: RemoteViews,
        button: Int,
        page: Int?,
    ) {
        views.setViewVisibility(button, if (page == null) View.INVISIBLE else View.VISIBLE)
        if (page != null) views.setOnClickPendingIntent(button, RssWidget.showPage(context, appWidgetId, page))
    }

    private fun part(layout: Int) = RemoteViews(context.packageName, layout)

    /** @param intent with an address of its own for each widget and page, by which Android tells them apart */
    private fun open(intent: Intent): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /** Opened with the address of the tapped row, which Android fills in; that needs a changeable intent. */
    private fun openArticle(): PendingIntent {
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
