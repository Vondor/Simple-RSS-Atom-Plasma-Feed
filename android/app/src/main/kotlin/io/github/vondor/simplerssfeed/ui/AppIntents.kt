// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri
import io.github.vondor.simplerssfeed.MainActivity

/** Opens a page of the app from outside, for the buttons of the home screen widget. */
object AppIntents {
    private const val ACTION_LIST = "io.github.vondor.simplerssfeed.LIST"
    private const val ACTION_SETTINGS = "io.github.vondor.simplerssfeed.SETTINGS"
    private const val EXTRA_SEARCH = "search"

    /** The full list of a widget. With [search] the search field is ready to type. */
    fun list(
        context: Context,
        widgetId: Int,
        search: Boolean = false,
    ): Intent = intent(context, ACTION_LIST, widgetId, if (search) "search" else "list").putExtra(EXTRA_SEARCH, search)

    fun settings(
        context: Context,
        widgetId: Int,
    ): Intent = intent(context, ACTION_SETTINGS, widgetId, "settings")

    private fun intent(
        context: Context,
        action: String,
        widgetId: Int,
        page: String,
    ) = Intent(context, MainActivity::class.java)
        .setAction(action)
        // Android tells waiting intents apart by the address, not by the extras.
        .setData("widget:$widgetId/$page".toUri())
        .putExtra(EXTRA_APPWIDGET_ID, widgetId)
        // An app that is still open shows the page instead of opening a second time.
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    /** The page [intent] asks for, or null. Any app can send one, so only widgets that exist count. */
    internal fun page(
        intent: Intent,
        widgetIds: List<Int>,
    ): Page? {
        val id = intent.getIntExtra(EXTRA_APPWIDGET_ID, INVALID_APPWIDGET_ID)
        if (id !in widgetIds) return null
        return when (intent.action) {
            ACTION_LIST -> Page(Screen.LIST, id, search = intent.getBooleanExtra(EXTRA_SEARCH, false))
            ACTION_SETTINGS -> Page(Screen.SETTINGS, id)
            else -> null
        }
    }
}
