// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.net.FeedLoader
import io.github.vondor.simplerssfeed.data.WidgetRefresher
import io.github.vondor.simplerssfeed.data.WidgetStore
import io.github.vondor.simplerssfeed.language.Languages
import io.github.vondor.simplerssfeed.log.LogEntry
import io.github.vondor.simplerssfeed.log.PhoneState
import io.github.vondor.simplerssfeed.log.RefreshLog
import io.github.vondor.simplerssfeed.widget.WidgetUpdater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.IOException

/** One refresh of one widget: loads its feeds, stores what came and shows it. */
internal class RefreshWorker(
    context: Context,
    parameters: WorkerParameters,
) : CoroutineWorker(context, parameters) {
    private val widgetId = inputData.getInt(WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)

    private val cause = RefreshCause.entries.find { it.name == inputData.getString(CAUSE) } ?: RefreshCause.PLAN
    private val isPlanned = cause == RefreshCause.PLAN
    private val phone = PhoneState(applicationContext)
    private val entry =
        LogEntry(
            RefreshLog.of(applicationContext),
            // A repeating work keeps its id, and one that Android stopped starts again with it.
            "$id-${System.currentTimeMillis()}",
            "widget $widgetId, ${cause.text}" + if (runAttemptCount > 0) ", try ${runAttemptCount + 1}" else "",
        )

    override suspend fun doWork(): Result {
        note { started(listOf(phone.battery(), phone.limits(), phone.network())) }
        var end = "stopped before its end"
        try {
            return refresh { end = it }
        } catch (_: IOException) {
            // Nothing could be stored, for example on a full phone. The widget
            // stays as it is, and a repeating refresh tries again next time.
            end = "the phone could not store it"
            return Result.failure()
        } finally {
            if (isStopped && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) end += ", reason $stopReason"
            note { finished(end, listOf(phone.battery(), phone.limits(), phone.network())) }
            // Also when it failed or Android stopped it: the widget must not say for ever that it is refreshing.
            if (WidgetUpdater.refreshEnded(widgetId, id) && WidgetStore.of(applicationContext).isWidget(widgetId)) {
                showAtTheEnd()
            }
        }
    }

    /** @param says hears in a few words how it ended */
    private suspend fun refresh(says: (String) -> Unit): Result {
        val store = WidgetStore.of(applicationContext)
        val scheduler = RefreshScheduler(applicationContext)
        if (!isPlanned && store.isWidget(widgetId)) {
            scheduler.repeatFromNow(widgetId, store.settings(widgetId).refreshMinutes)
            WidgetUpdater.refreshStarted(widgetId, id)
            // Changed settings act at once and not only when the last feed has answered.
            show()
        }
        val noTitle = Languages.texts(applicationContext).getString(R.string.no_title)
        val refresher = WidgetRefresher(store, FeedLoader(report = entry)::load)
        val loaded = refresher.load(widgetId, noTitle)
        entry.loaded(loaded)
        if (isPlanned && loaded.isPhoneOffline && runAttemptCount + 1 < TRIES) {
            // Nobody waits for this one, and the articles are still good: no
            // message about a connection that is back in a minute.
            says("no feed reached, to be tried again soon")
            return Result.retry()
        }
        val content = refresher.keep(widgetId, loaded)
        // One at once is shown at its end, without the sign that it runs.
        if (content != null && isPlanned) show()
        // Removed in the meantime, or without Android telling the app.
        if (content == null) scheduler.cancel(widgetId)
        says(if (content == null) "the widget is gone" else "done")
        return Result.success()
    }

    /** The log is only an extra, so nothing that goes wrong with it may end the refresh. */
    private suspend fun note(what: LogEntry.() -> Unit) =
        withContext(NonCancellable + Dispatchers.IO) {
            try {
                entry.what()
            } catch (_: RuntimeException) {
                // Some phones refuse to say how they are.
            }
        }

    private suspend fun show() = withContext(Dispatchers.IO) { WidgetUpdater.update(applicationContext, widgetId) }

    private suspend fun showAtTheEnd() =
        withContext(NonCancellable) {
            try {
                show()
            } catch (_: IOException) {
                // Not readable either. The next refresh tries again.
            }
        }

    /** Asked for before Android 12 only; see [RefreshScheduler.enqueueNow]. */
    override suspend fun getForegroundInfo(): ForegroundInfo {
        val text = Languages.texts(applicationContext).getString(R.string.refreshing)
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

        /** The name of a [RefreshCause]; the planned one has none. */
        const val CAUSE = "cause"

        /** Of one planned refresh, half a minute and then a minute apart. */
        private const val TRIES = 3
        private const val CHANNEL = "refresh"
        private const val NOTIFICATION = 1
    }
}
