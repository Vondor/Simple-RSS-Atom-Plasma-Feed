// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.core.net.toUri
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.widget.ArticleLinks

/** The address to open for a link of a feed, or null when it is no web page (AGENTS.md, hard rule 5). */
internal fun webAddress(link: String): String? = link.takeIf(ArticleLinks::mayOpen)

/** Opens a web page in the browser; anything else opens nothing. */
internal fun openWebPage(
    context: Context,
    link: String,
) {
    val address = webAddress(link) ?: return
    val view = Intent(Intent.ACTION_VIEW, address.toUri().normalizeScheme()).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        context.startActivity(view)
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.app_no_browser, Toast.LENGTH_LONG).show()
    }
}
