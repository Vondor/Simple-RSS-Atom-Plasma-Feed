// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.os.Bundle

/** What a home screen widget shows in the room it has. */
internal enum class WidgetForm {
    /** Only the icon, with the title below it when there is one. */
    ICON,

    /** An icon for which even a short title has no room. */
    ICON_ONLY,

    /** Like [ONE_LINE_LIST], but the first page of a very long list has no buttons for the other pages. */
    ONE_PAGE_LIST,

    /** The list with a single line above it: the failure if there is one, else the title, else the last update. */
    ONE_LINE_LIST,

    /** The list without the search field, which would leave no room for articles. */
    LOW_LIST,

    LIST,
    ;

    val hasOneLine: Boolean get() = this == ONE_LINE_LIST || this == ONE_PAGE_LIST

    val isIcon: Boolean get() = this == ICON || this == ICON_ONLY

    companion object {
        // 3 x 2 cells by Android's old rule, 70 dp for each cell less 30; the cells of real home screens are larger.
        private const val LIST_WIDTH = 180
        private const val LIST_HEIGHT = 110

        // The same without the field.
        private const val UPDATED_HEIGHT = 80
        private const val UPDATED_HEIGHT_FOR_TEXT = 70

        // Title, field and last update take about 120 dp; one article takes 60 dp, or 100 with the largest text.
        private const val SEARCH_HEIGHT = 120
        private const val SEARCH_HEIGHT_FOR_TEXT = 90

        // Icon and gap, and one line of the title.
        private const val ICON_HEIGHT = 58
        private const val TITLE_HEIGHT = 18

        /** @param fontScale the text size set on the phone, 1 is normal */
        fun of(
            widthDp: Int,
            heightDp: Int,
            fontScale: Float,
        ): WidgetForm =
            when {
                // Android has not said yet.
                widthDp <= 0 || heightDp <= 0 -> {
                    LIST
                }

                widthDp < LIST_WIDTH || heightDp < LIST_HEIGHT -> {
                    if (heightDp < ICON_HEIGHT + TITLE_HEIGHT * fontScale) ICON_ONLY else ICON
                }

                heightDp < UPDATED_HEIGHT + UPDATED_HEIGHT_FOR_TEXT * fontScale -> {
                    ONE_LINE_LIST
                }

                heightDp < SEARCH_HEIGHT + SEARCH_HEIGHT_FOR_TEXT * fontScale -> {
                    LOW_LIST
                }

                else -> {
                    LIST
                }
            }
    }
}

/** The sizes of a widget with the phone held upright and on its side, in dp. */
internal data class WidgetSizes(
    val portrait: Pair<Int, Int>,
    val landscape: Pair<Int, Int>,
) {
    companion object {
        /** @param options of the widget, where the smaller width and the larger height belong together */
        fun of(options: Bundle) =
            WidgetSizes(
                portrait =
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH) to
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT),
                landscape =
                    options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH) to
                        options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
            )
    }
}

/** @property titleLines how many lines the title may have in a form with more than one line above the list */
internal data class WidgetShape(
    val form: WidgetForm,
    val titleLines: Int = 2,
)

/** The shapes for both sizes; Android picks the one it needs. */
internal data class WidgetForms(
    val portrait: WidgetShape,
    val landscape: WidgetShape,
) {
    companion object {
        /** The forms by size alone, then made smaller by [room] where the texts take too much of it. */
        fun of(
            sizes: WidgetSizes,
            fontScale: Float,
            room: WidgetRoom,
        ): WidgetForms {
            fun form(size: Pair<Int, Int>) =
                room.fit(WidgetForm.of(size.first, size.second, fontScale), size.first, size.second)
            return WidgetForms(form(sizes.portrait), form(sizes.landscape))
        }
    }
}
