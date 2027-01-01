// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.os.BundleCompat
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.language.AppLanguage
import io.github.vondor.simplerssfeed.language.Languages
import io.github.vondor.simplerssfeed.language.Languages.showIn
import io.github.vondor.simplerssfeed.ui.App
import io.github.vondor.simplerssfeed.ui.AppIntents
import io.github.vondor.simplerssfeed.ui.AppParts
import io.github.vondor.simplerssfeed.ui.Page
import io.github.vondor.simplerssfeed.ui.Pages
import io.github.vondor.simplerssfeed.ui.Screen
import io.github.vondor.simplerssfeed.widget.RssWidget
import io.github.vondor.simplerssfeed.widget.WidgetPreview
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

/** The app's only window; [AppIntents] opens it at a page. */
class MainActivity : ComponentActivity() {
    private lateinit var parts: AppParts
    private lateinit var pages: Pages

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        showIn(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        parts = AppParts.create(this)
        // Here and not in the first drawing: Android may hand over a new intent before it.
        val saved = savedInstanceState?.let { BundleCompat.getSerializable(it, PAGES, ArrayList::class.java) }
        pages = saved?.let(Pages::restore) ?: Pages(AppIntents.page(intent, parts.widgets.ids()))
        // Also for a new version or another language of the phone.
        saving.launch(Dispatchers.IO) {
            Languages.moveToAndroid(applicationContext)
            WidgetPreview.handOver(applicationContext)
        }
        setContent {
            App(parts, pages, save = ::save, choose = ::choose, leave = ::finish)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putSerializable(PAGES, pages.toSave())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val page = AppIntents.page(intent, parts.widgets.ids())
        when {
            page != null -> pages.startWith(page)

            // Opened by its icon: not the page that a widget once asked for.
            pages.cameFromWidget -> pages.startWith(Page(Screen.START))
        }
    }

    /** @param language null for the same as the phone */
    private fun choose(language: AppLanguage?) {
        Languages.choose(this, language)
        RssWidget.showAll(this)
        // From Android 13 on Android does it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recreate()
    }

    /** Stores the settings when their page goes away; the app may end right after. */
    private fun save(
        widgetId: Int,
        settings: WidgetSettings,
    ) {
        // Turning the phone does not end the page. A widget that is gone gets no settings again.
        if (isChangingConfigurations || widgetId !in parts.widgets.ids()) return
        val app: Context = applicationContext
        val parts = parts
        saving.launch {
            try {
                var before: WidgetSettings? = null
                val after =
                    parts.store.updateSettings(widgetId) {
                        before = it
                        settings
                    }
                if (after != before) parts.refreshes.settingsChanged(widgetId)
            } catch (_: IOException) {
                Toast.makeText(Languages.texts(app), R.string.app_storage_problem, Toast.LENGTH_LONG).show()
            }
        }
    }

    private companion object {
        const val PAGES = "pages"

        /** Outlives the window. It begins at once, so a list that opens next already waits for the new settings. */
        val saving = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}
