// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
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
import io.github.vondor.simplerssfeed.language.Languages

/**
 * The picture of the widget in the phone's list of widgets. Android takes it
 * from widget_info.xml; from Android 15 on an app can also hand it over, and
 * home screens prefer that one. It shows invented articles only.
 */
internal object WidgetPreview {
    private const val FILE = "preview"
    private const val HANDED_OVER = "handedOver"

    private val texts =
        mapOf(
            R.id.preview_title to R.string.widget_preview_title,
            R.id.preview_search to R.string.app_search,
            R.id.preview_updated to R.string.widget_preview_updated,
            R.id.preview_title_1 to R.string.widget_preview_title_1,
            R.id.preview_details_1 to R.string.widget_preview_details_1,
            R.id.preview_title_2 to R.string.widget_preview_title_2,
            R.id.preview_details_2 to R.string.widget_preview_details_2,
            R.id.preview_title_3 to R.string.widget_preview_title_3,
            R.id.preview_details_3 to R.string.widget_preview_details_3,
            R.id.preview_title_4 to R.string.widget_preview_title_4,
            R.id.preview_details_4 to R.string.widget_preview_details_4,
        )

    /** The example in the app's language; the layout alone would have the one of the home screen. */
    fun views(context: Context): RemoteViews {
        val shown = Languages.texts(context)
        return RemoteViews(context.packageName, R.layout.widget_preview).apply {
            texts.forEach { (view, text) -> setTextViewText(view, shown.getString(text)) }
        }
    }

    /** Hands it over once for each version and language, because Android allows only a few a day. */
    @WorkerThread
    fun handOver(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val manager = AppWidgetManager.getInstance(context) ?: return
        val notes = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val current = "${BuildConfig.VERSION_NAME} ${Languages.shown(context).toLanguageTag()}"
        if (notes.getString(HANDED_OVER, null) == current) return
        val taken =
            manager.setWidgetPreview(
                ComponentName(context, RssWidget::class.java),
                AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN,
                views(context),
            )
        if (taken) notes.edit { putString(HANDED_OVER, current) }
    }
}
