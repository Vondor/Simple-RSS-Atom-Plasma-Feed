// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import java.io.IOException
import java.util.concurrent.Executors

/** The home screen widget as Android sees it. */
class RssWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) = inBackground { appWidgetIds.forEach { WidgetUpdater.update(context, it) } }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        if (intent.action != ACTION_SHOW_PAGE) {
            super.onReceive(context, intent)
            return
        }
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val page = intent.getIntExtra(EXTRA_PAGE, 0)
        inBackground { WidgetUpdater.update(context, id, page) }
    }

    /** Reading and sending many articles takes too long for the main thread. */
    private fun inBackground(work: () -> Unit) {
        val result = goAsync()
        worker.execute {
            try {
                work()
            } catch (_: IOException) {
                // The storage does not work now, for example on a full phone: the widget stays as it is.
            } finally {
                result.finish()
            }
        }
    }

    internal companion object {
        private const val ACTION_SHOW_PAGE = "io.github.vondor.simplerssfeed.widget.SHOW_PAGE"
        private const val EXTRA_PAGE = "page"

        // One thread, so updates of a widget never overtake each other.
        private val worker = Executors.newSingleThreadExecutor()

        fun showPage(
            context: Context,
            appWidgetId: Int,
            page: Int,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, RssWidget::class.java)
                    .setAction(ACTION_SHOW_PAGE)
                    // Keeps the buttons of different widgets and pages apart.
                    .setData("articles:$appWidgetId/$page".toUri())
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    .putExtra(EXTRA_PAGE, page),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
    }
}
