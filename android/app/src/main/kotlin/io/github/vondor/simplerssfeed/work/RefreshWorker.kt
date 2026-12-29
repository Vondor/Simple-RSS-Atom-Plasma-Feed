// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.data.WidgetRefresher
import io.github.vondor.simplerssfeed.data.WidgetStore
import io.github.vondor.simplerssfeed.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** One refresh of one widget: loads its feeds, stores what came and shows it. */
internal class RefreshWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val widgetId = inputData.getInt(WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

    override suspend fun doWork(): Result {
        val store = WidgetStore.of(applicationContext)
        val scheduler = RefreshScheduler(applicationContext)
        return try {
            if (inputData.getBoolean(AT_ONCE, false) && store.isWidget(widgetId)) {
                scheduler.repeatFromNow(widgetId, store.settings(widgetId).refreshMinutes)
                // Changed settings act at once and not only when the last feed has answered.
                show()
            }
            val content = WidgetRefresher(store).refresh(widgetId, applicationContext.getString(R.string.no_title))
            // Removed in the meantime, or without Android telling the app.
            if (content == null) scheduler.cancel(widgetId) else show()
            Result.success()
        } catch (_: IOException) {
            // Nothing could be stored, for example on a full phone. The widget
            // stays as it is, and a repeating refresh tries again next time.
            Result.failure()
        }
    }

    private suspend fun show() = withContext(Dispatchers.IO) { WidgetUpdater.update(applicationContext, widgetId) }

    /** Asked for before Android 12 only; see [RefreshScheduler.enqueueNow]. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val text = applicationContext.getString(R.string.refreshing)
        applicationContext
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, text, NotificationManager.IMPORTANCE_LOW))
        val notification =
            Notification
                .Builder(applicationContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_refresh)
                .setContentTitle(text)
                .build()
        return ForegroundInfo(NOTIFICATION, notification)
    }

    companion object {
        const val WIDGET_ID = "widgetId"
        const val AT_ONCE = "atOnce"
        private const val CHANNEL = "refresh"
        private const val NOTIFICATION = 1
    }
}
