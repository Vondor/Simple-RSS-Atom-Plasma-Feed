// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.net.toUri
import io.github.vondor.simplerssfeed.data.WidgetStore
import io.github.vondor.simplerssfeed.language.Languages
import io.github.vondor.simplerssfeed.work.RefreshCause
import io.github.vondor.simplerssfeed.work.RefreshScheduler
import io.github.vondor.simplerssfeed.work.await
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.util.concurrent.Executors

/** The home screen widget as Android sees it. */
class RssWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) = inBackground {
        // Also comes after a restart of the phone and an update of the app.
        Languages.moveToAndroid(context)
        val store = WidgetStore.of(context)
        val scheduler = RefreshScheduler(context)
        appWidgetIds.forEach { id ->
            if (store.isStored(id)) {
                scheduler.keepRepeating(id, runBlocking { store.settings(id) }.refreshMinutes).await()
            } else {
                scheduler.enqueueNow(id, RefreshCause.NEW).await()
            }
            WidgetUpdater.update(context, id)
        }
        cleanUp(context, store, appWidgetIds)
        WidgetPreview.handOver(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = inBackground { WidgetUpdater.resized(context, appWidgetId) }

    override fun onDeleted(
        context: Context,
        appWidgetIds: IntArray,
    ) = inBackground {
        val scheduler = RefreshScheduler(context)
        appWidgetIds.forEach(scheduler::cancel)
        appWidgetIds.forEach(WidgetUpdater::forget)
        runBlocking { appWidgetIds.forEach { WidgetStore.of(context).remove(it) } }
    }

    /** Deletes what is left of widgets whose removal the app missed. */
    private fun cleanUp(
        context: Context,
        store: WidgetStore,
        updated: IntArray,
    ) {
        val all = AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, RssWidget::class.java))
        // Settings are at stake, so not when Android's answer is odd.
        if (updated.isNotEmpty() && updated.all { it in all }) runBlocking { store.removeAllExcept(all.toSet()) }
    }

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        when (intent.action) {
            ACTION_SHOW_PAGE -> {
                val page = intent.getIntExtra(EXTRA_PAGE, 0)
                inBackground { WidgetUpdater.update(context, id, page) }
            }

            ACTION_REFRESH -> {
                // Android may end the app right after this, so it has to be noted by then.
                inBackground { RefreshScheduler(context).enqueueNow(id, RefreshCause.WIDGET).await() }
            }

            // Another language of the phone, or of this app in the phone's settings.
            Intent.ACTION_LOCALE_CHANGED -> {
                inBackground { showAllNow(context) }
            }

            else -> {
                super.onReceive(context, intent)
            }
        }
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
        private const val ACTION_REFRESH = "io.github.vondor.simplerssfeed.widget.REFRESH"
        private const val EXTRA_PAGE = "page"

        // One thread, so updates of a widget never overtake each other.
        private val worker = Executors.newSingleThreadExecutor()

        /** Shows every widget again, in the language chosen now. Returns at once. */
        fun showAll(context: Context) {
            val app = context.applicationContext
            worker.execute { showAllNow(app) }
        }

        private fun showAllNow(context: Context) {
            WidgetUpdater.updateAll(context)
            WidgetPreview.handOver(context)
        }

        fun refresh(
            context: Context,
            appWidgetId: Int,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                0,
                Intent(context, RssWidget::class.java)
                    .setAction(ACTION_REFRESH)
                    // Keeps the buttons of different widgets apart.
                    .setData("widget:$appWidgetId".toUri())
                    // Someone waits for it, so Android must not put it behind other work.
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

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
