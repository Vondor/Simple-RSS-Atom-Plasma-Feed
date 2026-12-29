// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import io.github.vondor.simplerssfeed.R

/**
 * Opens a tapped article in the browser and shows nothing itself. The address
 * comes from a feed, so it is checked here again, right before it is opened.
 */
class OpenArticleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val link = intent.data
        if (link != null && ArticleLinks.mayOpen(link.toString())) {
            val view =
                Intent(Intent.ACTION_VIEW, link.normalizeScheme())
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
