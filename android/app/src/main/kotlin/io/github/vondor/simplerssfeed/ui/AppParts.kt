// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import io.github.vondor.simplerssfeed.data.WidgetStore
import io.github.vondor.simplerssfeed.widget.RssWidget
import io.github.vondor.simplerssfeed.work.RefreshScheduler

/** What the screens need from the phone and from the rest of the app. */
internal class AppParts(
    val store: WidgetStore,
    val widgets: HomeWidgets,
    val refreshes: Refreshes,
) {
    companion object {
        /** Tests put their own parts here before they open the app. */
        @Volatile
        var create: (Context) -> AppParts = ::ofPhone

        fun ofPhone(context: Context): AppParts {
            val store = WidgetStore.of(context)
            return AppParts(
                store = store,
                widgets = PhoneWidgets(context.applicationContext),
                // The place where the refreshing in the background plugs in.
                refreshes = RefreshScheduler(context),
            )
        }
    }
}

/** Starts refreshes. Both return at once; the screens see the result through [WidgetStore.changes]. */
interface Refreshes {
    /** The user asked for it. */
    fun refreshNow(widgetId: Int)

    /** The settings are stored and differ from the ones before. */
    fun settingsChanged(widgetId: Int)
}

/** The app's widgets on the home screen. */
internal interface HomeWidgets {
    fun ids(): List<Int>

    /** Whether the home screen has a dialog of its own for adding a widget. */
    val canAdd: Boolean

    /** Opens that dialog; false when the home screen refuses. */
    fun add(): Boolean
}

private class PhoneWidgets(
    private val context: Context,
) : HomeWidgets {
    // Null on the rare devices without home screen widgets.
    private val manager: AppWidgetManager? = AppWidgetManager.getInstance(context)
    private val widget = ComponentName(context, RssWidget::class.java)

    override fun ids(): List<Int> =
        manager
            ?.getAppWidgetIds(widget)
            .orEmpty()
            .toList()

    override val canAdd: Boolean get() = manager?.isRequestPinAppWidgetSupported == true

    override fun add(): Boolean =
        try {
            manager?.requestPinAppWidget(widget, null, null) == true
        } catch (_: IllegalStateException) {
            // Android allows it only while the app is on the screen.
            false
        }
}

private fun IntArray?.orEmpty(): IntArray = this ?: IntArray(0)
