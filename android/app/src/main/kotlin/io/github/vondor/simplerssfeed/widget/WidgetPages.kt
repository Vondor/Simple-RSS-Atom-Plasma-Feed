// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast

/**
 * Splits a very long list into pages that Android can send to the home screen.
 *
 * Up to Android 14 the home screen asks for one row at a time, so everything is
 * one page. Since Android 15 (RemoteViews.collectAllIntents and
 * RemoteViewsFactory.getRemoteCollectionItems in its source) all rows travel in
 * one piece: Android drops, without a word, the rows beyond 800,000 bytes, and
 * all transfers of a process at one time share about 1 MB (documentation of
 * TransactionTooLargeException). Measured on Android 16: 506,000 bytes arrive in
 * one piece, 1,012,456 do not. A page is well below that, so that two widgets
 * can change at the same time. An update can hold the page twice, once for the
 * upright phone and once for the lying one, so a page is half of 400,000.
 */
internal object WidgetPages {
    const val MAX_BYTES = 200_000

    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.VANILLA_ICE_CREAM)
    val sendsAllRowsAtOnce = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM

    fun of(rows: List<ArticleRow>): List<IntRange> =
        if (sendsAllRowsAtOnce) split(rows.map { it.bytes }, MAX_BYTES) else listOf(rows.indices)

    /** Ranges that cover all rows in order; always at least one, never an empty one unless there are no rows. */
    fun split(
        sizes: List<Int>,
        maxBytes: Int,
    ): List<IntRange> {
        val pages = mutableListOf<IntRange>()
        var start = 0
        var bytes = 0
        sizes.forEachIndexed { index, size ->
            if (index > start && bytes + size > maxBytes) {
                pages += start until index
                start = index
                bytes = 0
            }
            bytes += size
        }
        pages += start until sizes.size
        return pages
    }
}
