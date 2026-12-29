// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Context
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.data.WidgetRefresher
import io.github.vondor.simplerssfeed.data.WidgetStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Refreshes only as long as Android keeps the app running, and shows nothing in
 * the home screen widget. It stands in until the refreshing in the background
 * is there ([AppParts.ofPhone]) and goes away with it.
 */
internal class RefreshWhileOpen private constructor(
    private val noTitle: () -> String,
    store: WidgetStore,
) : Refreshes {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val refresher = WidgetRefresher(store)
    private val running = HashMap<Int, Job>()

    override fun refreshNow(widgetId: Int) {
        running[widgetId]?.cancel()
        running[widgetId] =
            scope.launch {
                try {
                    refresher.refresh(widgetId, noTitle())
                } catch (_: IOException) {
                    // Nothing was stored: the list stays as it is.
                }
            }
    }

    override fun settingsChanged(widgetId: Int) = refreshNow(widgetId)

    companion object {
        private var instance: RefreshWhileOpen? = null

        /** One for the app, so that a newer refresh finds the one it replaces. Main thread only. */
        fun of(
            app: Context,
            store: WidgetStore,
        ) = instance ?: RefreshWhileOpen({ app.getString(R.string.app_no_title) }, store).also { instance = it }
    }
}
