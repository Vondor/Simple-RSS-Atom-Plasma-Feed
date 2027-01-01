// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import io.github.vondor.simplerssfeed.widget.WidgetForm.ICON
import io.github.vondor.simplerssfeed.widget.WidgetForm.ICON_ONLY
import io.github.vondor.simplerssfeed.widget.WidgetForm.LIST
import io.github.vondor.simplerssfeed.widget.WidgetForm.LOW_LIST
import io.github.vondor.simplerssfeed.widget.WidgetForm.ONE_LINE_LIST
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetFormTest {
    private fun check(
        expected: WidgetForm,
        widthDp: Int,
        heightDp: Int,
        fontScale: Float = 1f,
    ) = assertEquals("$widthDp x $heightDp, text $fontScale", expected, WidgetForm.of(widthDp, heightDp, fontScale))

    @Test
    fun belowThreeByTwoCellsItIsAnIcon() {
        check(LIST, 360, 520)
        check(LIST, 180, 210)
        check(ICON, 179, 520)
        check(ONE_LINE_LIST, 180, 110)
        check(ICON, 360, 109)
        check(ICON, 80, 90)
    }

    @Test
    fun theSearchFieldNeedsRoomForArticlesBelowIt() {
        check(LIST, 360, 210)
        check(LOW_LIST, 360, 209)
        check(LIST, 360, 300, fontScale = 2f)
        check(LOW_LIST, 360, 299, fontScale = 2f)
    }

    @Test
    fun aVeryLowListHasOneLineAboveIt() {
        check(LOW_LIST, 360, 150)
        check(ONE_LINE_LIST, 360, 149)
        check(LOW_LIST, 360, 220, fontScale = 2f)
        check(ONE_LINE_LIST, 360, 219, fontScale = 2f)
    }

    @Test
    fun theTitleBelowTheIconNeedsRoomToo() {
        check(ICON, 60, 76)
        check(ICON_ONLY, 60, 75)
        check(ICON_ONLY, 60, 93, fontScale = 2f)
    }

    @Test
    fun withoutASizeItIsTheList() {
        check(LIST, 0, 0)
        check(LIST, 0, 80)
    }
}
