// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.content.Context
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.ui.LARGE_TEXT
import io.github.vondor.simplerssfeed.ui.ShownTimes
import io.github.vondor.simplerssfeed.ui.failedLine
import io.github.vondor.simplerssfeed.ui.updatedLine

/**
 * Measures the texts above the articles, whose lines depend on the widget's
 * width, its title and whether feeds failed. Where they would leave no room for
 * an article, the widget takes a form with less above the list.
 *
 * The sizes are those of the layouts widget, widget_title, widget_search,
 * widget_updated and widget_failed.
 */
internal class WidgetRoom(
    private val context: Context,
    private val content: WidgetContent,
    private val hasPages: Boolean,
) {
    private val metrics = context.resources.displayMetrics
    private val fontScale = context.resources.configuration.fontScale

    /** [form] with as many lines of the title as fit, or the next one that leaves room for an article in a widget of this size. */
    fun fit(
        form: WidgetForm,
        widthDp: Int,
        heightDp: Int,
    ): WidgetShape {
        if (form.isIcon || widthDp <= 0 || heightDp <= 0) return WidgetShape(form)
        return listOf(WidgetForm.LIST, WidgetForm.LOW_LIST)
            .filter { it <= form }
            .flatMap { possible -> titleLines().map { WidgetShape(possible, it) } }
            .firstOrNull { heightDp - above(it, widthDp) >= ARTICLE + ARTICLE_FOR_TEXT * fontScale }
            ?: WidgetShape(WidgetForm.ONE_LINE_LIST).takeIf { !hasPages || heightDp >= TOP + 2 * BUTTON + ROW }
            ?: WidgetShape(WidgetForm.ONE_PAGE_LIST)
    }

    /** The height of everything but the articles, in dp. */
    private fun above(
        shape: WidgetShape,
        widthDp: Int,
    ): Float {
        val parts =
            listOfNotNull<(Int) -> Float>(
                content.title.takeIf { it.isNotEmpty() }?.let { title ->
                    { width -> text(title, TITLE_SP, width, bold = true, maxLines = shape.titleLines) }
                },
                { _: Int -> SEARCH }.takeIf { content.showSearch && shape.form == WidgetForm.LIST },
                ::updated,
            )
        // The first part stands beside the buttons, the others below them.
        val beside = maxOf(BUTTON, parts.first()(widthDp - BUTTONS_AND_SIDES))
        val below = parts.drop(1).sumOf { it(widthDp - SIDES).toDouble() }.toFloat()
        return TOP + beside + below + (if (hasPages) BUTTON else 0f)
    }

    /** The title cannot be scrolled, so a large one gets more lines where the articles leave it the room. */
    private fun titleLines(): List<Int> = if (fontScale > LARGE_TEXT) listOf(LINES_OF_LARGE_TITLE, 2) else listOf(2)

    private fun updated(widthDp: Int): Float {
        val updated = text(context.resources.updatedLine(content, ShownTimes(context)), SMALL_SP, widthDp)
        val failed = context.resources.failedLine(content) ?: return updated + PADDING
        return maxOf(BUTTON, updated + text(failed, SMALL_SP, widthDp, bold = true) + PADDING + GAP)
    }

    private fun text(
        text: String,
        sp: Float,
        widthDp: Int,
        bold: Boolean = false,
        maxLines: Int = Int.MAX_VALUE,
    ): Float {
        val paint = TextPaint(TextPaint.ANTI_ALIAS_FLAG)
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        if (bold) paint.typeface = Typeface.DEFAULT_BOLD
        val width = (widthDp * metrics.density).toInt().coerceAtLeast(1)
        val layout =
            StaticLayout.Builder
                .obtain(text, 0, text.length, paint, width)
                .setMaxLines(maxLines)
                .setEllipsize(TextUtils.TruncateAt.END.takeIf { maxLines != Int.MAX_VALUE })
                .build()
        return layout.height / metrics.density
    }

    companion object {
        private const val TITLE_SP = 19f
        private const val SMALL_SP = 13f
        private const val BUTTON = 48f
        private const val SEARCH = 48f

        // The least of a list that can still be read, scrolled and tapped.
        private const val ROW = 48f
        private const val SIDES = 32

        // 16 dp before the text, two buttons and 4 dp after them.
        private const val BUTTONS_AND_SIDES = 116

        // The larger one of the two, and the line above the articles.
        private const val TOP = 11f

        // Above and below the last update, and between its two lines.
        private const val PADDING = 14f
        private const val GAP = 2f

        // One article with a title of one line: 60 dp, or 95 with the largest text.
        private const val ARTICLE = 25f
        private const val ARTICLE_FOR_TEXT = 35f

        private const val LINES_OF_LARGE_TITLE = 6

        /** How many small lines fit beside the buttons without making that row higher. */
        fun smallLines(context: Context): Int = if (context.resources.configuration.fontScale > 1f) 1 else 2
    }
}
