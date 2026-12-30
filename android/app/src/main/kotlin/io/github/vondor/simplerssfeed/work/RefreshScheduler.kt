// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.work

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.PowerManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.vondor.simplerssfeed.ui.Refreshes
import java.io.IOException
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Says when the feeds of a widget are loaded; [RefreshWorker] does it. Every
 * widget has two works of its own, so widgets never wait for each other:
 *
 * - one that runs at once. A newer one ends a running one.
 * - one that repeats in the widget's interval. Each refresh at once starts its
 *   time anew, so the two do not meet.
 *
 * The repeating one waits for a network. That is more than a wish: Android cuts
 * an app in the background off from the network, and only a work that asked for
 * one gets through (AGENTS.md, "Refreshing"). Someone waits for the one
 * at once, so without a network it has to end with "no connection".
 *
 * WorkManager keeps the plan across a restart of the phone and an
 * update of the app. Its names and data hold the widget's number only, because
 * it writes them to the log.
 */
class RefreshScheduler(
    context: Context,
) : Refreshes {
    private val app = context.applicationContext
    private val work get() = WorkManager.getInstance(app)

    /** Loads the widget's feeds now. Returns at once and may be called from any thread. */
    override fun refreshNow(widgetId: Int) {
        enqueueNow(widgetId, RefreshCause.APP)
    }

    /**
     * For after a change of the stored settings: shows the widget with them,
     * loads its feeds now and then in the new interval. Returns at once and may
     * be called from any thread.
     */
    override fun settingsChanged(widgetId: Int) {
        // The worker reads interval and feeds itself, so there is nothing to tell it.
        enqueueNow(widgetId, RefreshCause.SETTINGS)
    }

    /** [refreshNow] for callers that must know when it is written down; see [await]. */
    internal fun enqueueNow(
        widgetId: Int,
        cause: RefreshCause,
    ): Operation {
        val request =
            OneTimeWorkRequestBuilder<RefreshWorker>()
                .setInputData(workDataOf(RefreshWorker.WIDGET_ID to widgetId, RefreshWorker.CAUSE to cause.name))
        // Expedited work also runs, and gets a connection, while Android saves
        // battery or data. Before Android 12 it needs a notification for that, so
        // there it is used only when something is being saved.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S || isSaving()) {
            request.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        }
        if (hasNetwork()) request.setConstraints(NEEDS_NETWORK)
        return work.enqueueUniqueWork(nowName(widgetId), ExistingWorkPolicy.REPLACE, request.build())
    }

    /** Starts the repeating refresh, first in [minutes]; one that is planned already is replaced. */
    internal fun repeatFromNow(
        widgetId: Int,
        minutes: Int,
    ): Operation = repeat(widgetId, minutes, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)

    /**
     * Makes sure that the repeating refresh is planned; one that is planned
     * already keeps its time. An older version of the app may have planned it
     * without asking for a network, so the rest is written anew.
     */
    internal fun keepRepeating(
        widgetId: Int,
        minutes: Int,
    ): Operation = repeat(widgetId, minutes, ExistingPeriodicWorkPolicy.UPDATE)

    /** Ends everything for a widget that was removed. */
    internal fun cancel(widgetId: Int) {
        work.cancelUniqueWork(nowName(widgetId))
        work.cancelUniqueWork(repeatName(widgetId))
    }

    private fun repeat(
        widgetId: Int,
        minutes: Int,
        policy: ExistingPeriodicWorkPolicy,
    ): Operation {
        val interval = minutes.toLong()
        val request =
            PeriodicWorkRequestBuilder<RefreshWorker>(interval, TimeUnit.MINUTES)
                .setInitialDelay(interval, TimeUnit.MINUTES)
                .setInputData(workDataOf(RefreshWorker.WIDGET_ID to widgetId))
                .setConstraints(NEEDS_NETWORK)
                .build()
        return work.enqueueUniquePeriodicWork(repeatName(widgetId), policy, request)
    }

    /** Whether there is now what [NEEDS_NETWORK] asks for, which includes that Android found it to work. */
    private fun hasNetwork(): Boolean =
        try {
            val connectivity = app.getSystemService(ConnectivityManager::class.java)
            val network = connectivity.activeNetwork?.let(connectivity::getNetworkCapabilities)
            network?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
                network.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        } catch (_: SecurityException) {
            // Some phones throw it here for no reason.
            false
        }

    private fun isSaving(): Boolean =
        app.getSystemService(PowerManager::class.java).isPowerSaveMode ||
            app.getSystemService(ConnectivityManager::class.java).restrictBackgroundStatus ==
            ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    internal companion object {
        private val NEEDS_NETWORK = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun nowName(widgetId: Int) = "refresh-now-$widgetId"

        fun repeatName(widgetId: Int) = "refresh-repeat-$widgetId"
    }
}

/** What started a refresh; the [text] is for the log the user can read. */
internal enum class RefreshCause(
    val text: String,
) {
    PLAN("planned"),
    WIDGET("button in the widget"),
    APP("button in the app"),
    SETTINGS("changed settings"),
    NEW("new widget"),
}

/** Waits until it is written down, so that it happens even if Android ends the app now. */
internal fun Operation.await() {
    try {
        result.get()
    } catch (_: ExecutionException) {
        throw IOException("the refresh could not be planned")
    }
}
