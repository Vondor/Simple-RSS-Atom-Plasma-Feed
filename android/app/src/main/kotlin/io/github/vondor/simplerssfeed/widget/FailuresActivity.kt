// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.net.toUri
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.language.Languages.showIn
import io.github.vondor.simplerssfeed.ui.AppIntents
import io.github.vondor.simplerssfeed.ui.AppTheme
import io.github.vondor.simplerssfeed.ui.FailureDialog
import io.github.vondor.simplerssfeed.ui.orNullOnFullPhone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A small window over the home screen: which feeds of a widget failed and why. */
class FailuresActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        showIn(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent.data?.schemeSpecificPart?.toIntOrNull() ?: return finish()
        setContent {
            var content by remember { mutableStateOf<WidgetContent?>(null) }
            LaunchedEffect(Unit) {
                content =
                    orNullOnFullPhone {
                        withContext(Dispatchers.IO) { WidgetArticles.source.load(this@FailuresActivity, widgetId) }
                    }
                // A refresh may have succeeded since the tap; the orange line is gone then, too.
                if (content?.failed.isNullOrEmpty()) finish()
            }
            content?.takeIf { it.failed.isNotEmpty() }?.let {
                AppTheme { FailureDialog(it, onSettings = { openSettings(widgetId) }, onClose = ::finish) }
            }
        }
    }

    private fun openSettings(widgetId: Int) {
        startActivity(AppIntents.settings(this, widgetId))
        finish()
    }

    internal companion object {
        fun intent(
            context: Context,
            appWidgetId: Int,
        ): Intent =
            Intent(context, FailuresActivity::class.java)
                // By its address Android tells the windows of different widgets apart.
                .setData("failures:$appWidgetId".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
