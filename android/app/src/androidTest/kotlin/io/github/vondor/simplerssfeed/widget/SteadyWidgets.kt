// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Keeps Android from emptying a widget while a test looks at it.
 *
 * When an app switches one of its parts on or off, Android shows the first,
 * empty layout in all its widgets until the app has sent them again.
 * WorkManager does that when the first work comes and when the last one goes.
 * With a widget on the home screen there is always work, so users can see it
 * once, after their first widget; tests remove their last widget all the time.
 */
internal object SteadyWidgets {
    private const val NAME = "keeps-the-widgets-steady"
    private const val PART = "androidx.work.impl.background.systemalarm.RescheduleReceiver"
    private const val WAIT_S = 30L
    private const val WIDGET_SERVICE_MS = 1_000L

    /** Work that stays until the app is removed after the tests. Call it before a widget is added. */
    fun keep(context: Context) {
        val part = ComponentName(context, PART)
        val on = context.packageManager.getComponentEnabledSetting(part) == ENABLED
        val changed = CountDownLatch(1)
        val receiver =
            object : BroadcastReceiver() {
                override fun onReceive(
                    context: Context,
                    intent: Intent,
                ) {
                    if (intent.data?.schemeSpecificPart == context.packageName) changed.countDown()
                }
            }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_CHANGED).apply { addDataScheme("package") }
        context.registerReceiver(receiver, filter)
        try {
            val work = OneTimeWorkRequestBuilder<Never>().setInitialDelay(365, TimeUnit.DAYS).build()
            WorkManager
                .getInstance(context)
                .enqueueUniqueWork(NAME, ExistingWorkPolicy.KEEP, work)
                .result
                .get()
            if (!on) {
                changed.await(WAIT_S, TimeUnit.SECONDS)
                // The widget service hears of it at about the same time.
                SystemClock.sleep(WIDGET_SERVICE_MS)
            }
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    private const val ENABLED = PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    class Never(
        context: Context,
        parameters: WorkerParameters,
    ) : Worker(context, parameters) {
        override fun doWork() = Result.success()
    }
}
