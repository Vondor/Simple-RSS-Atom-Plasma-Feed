// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.Context
import android.text.format.DateFormat
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
            val content = WidgetArticles.source.load(context, appWidgetId)
            val date = dateFormat(context)
            val rows =
                content.articles.map { article ->
                    ArticleRow.of(article, article.time?.let { date.format(Date(it)) } ?: article.rawDate)
                }
            return WidgetList(content, rows)
        }

        /** Day and time in the order of the phone's language, with its 12 or 24 hours. */
        private fun dateFormat(context: Context): SimpleDateFormat {
            val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
            val day = DateFormat.getBestDateTimePattern(locale, "yyyyMMdd")
            val time = DateFormat.getBestDateTimePattern(locale, if (DateFormat.is24HourFormat(context)) "Hm" else "hm")
            return SimpleDateFormat("$day $time", locale)
        }
    }
}
