// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.Context
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.language.Languages
import io.github.vondor.simplerssfeed.ui.ShownTimes

/** Loads a widget's content and turns it into rows and pages, the same way for the frame and for its list. */
internal class WidgetList private constructor(
    /** Also says when the articles came and which feeds failed. */
    val content: WidgetContent,
    val rows: List<ArticleRow>,
) {
    val pages: List<IntRange> = WidgetPages.of(rows)

    /** The page to show when [wanted] was asked for; the list may have become shorter since. */
    fun pageNumber(wanted: Int): Int = wanted.coerceIn(pages.indices)

    companion object {
        fun load(
            context: Context,
            appWidgetId: Int,
        ): WidgetList {
            val content = Languages.titlesIn(context, WidgetArticles.source.load(context, appWidgetId))
            val times = ShownTimes(context)
            return WidgetList(content, content.articles.map { ArticleRow.of(it, times.of(it)) })
        }
    }
}
