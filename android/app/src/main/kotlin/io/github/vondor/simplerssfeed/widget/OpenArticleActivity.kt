// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.core.net.toUri
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.language.Languages.showIn

/**
 * Opens a tapped article in the browser and shows nothing itself. The address
 * comes from a feed, so it is checked here again, right before it is opened.
 *
 * The manifest names every change of the phone for it: Android would otherwise
 * start it anew when the phone is turned at that moment, and open the article twice.
 */
class OpenArticleActivity : Activity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase)
        showIn(newBase)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.dataString?.let(ArticleLinks::toOpen)
        if (link != null) {
            val view =
                Intent(Intent.ACTION_VIEW, link.toUri().normalizeScheme())
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                startActivity(view)
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, R.string.no_browser, Toast.LENGTH_LONG).show()
            }
        }
        finish()
    }
}
