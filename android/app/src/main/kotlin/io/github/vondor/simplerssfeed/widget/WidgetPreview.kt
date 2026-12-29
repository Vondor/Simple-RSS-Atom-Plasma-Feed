// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.WorkerThread
import androidx.core.content.edit
import io.github.vondor.simplerssfeed.BuildConfig
import io.github.vondor.simplerssfeed.R

/**
 * The picture of the widget in the phone's list of widgets. Android takes it
 * from widget_info.xml; from Android 15 on an app can also hand it over, and
 * home screens prefer that one. It shows invented articles only.
 */
internal object WidgetPreview {
    private const val FILE = "preview"
    private const val HANDED_OVER = "handedOver"

    /** Hands it over once for each version and language, because Android allows only a few a day. */
    @WorkerThread
    fun handOver(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val manager = AppWidgetManager.getInstance(context) ?: return
        val notes = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val current = "${BuildConfig.VERSION_NAME} ${context.resources.configuration.locales.toLanguageTags()}"
        if (notes.getString(HANDED_OVER, null) == current) return
        val taken =
            manager.setWidgetPreview(
                ComponentName(context, RssWidget::class.java),
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                RemoteViews(context.packageName, R.layout.widget_preview),
            )
        if (taken) notes.edit { putString(HANDED_OVER, current) }
    }
}
