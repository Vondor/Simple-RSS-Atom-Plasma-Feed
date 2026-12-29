// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PagesTest {
    private val list = Page(Screen.LIST, 7, search = true)
    private val settings = Page(Screen.SETTINGS, 7)

    @Test
    fun goesBackThroughThePages() {
        val pages = Pages(null)
        pages.open(list)
        pages.open(settings)
        pages.open(settings)
        pages.back()
        assertEquals(list, pages.current.page)
        pages.back()
        pages.back()
        assertEquals(Page(Screen.START), pages.current.page)
        assertEquals(2, pages.takeClosed().size)
        assertEquals(0, pages.takeClosed().size)
    }

    @Test
    fun aPageFromTheWidgetStandsAlone() {
        val pages = Pages(null)
        assertFalse(pages.cameFromWidget)
        pages.open(list)
        val before = pages.current.key
        pages.startWith(list)
        assertTrue(pages.cameFromWidget)
        assertFalse(pages.canGoBack)
        assertTrue("a new visit, with an empty search", pages.current.key != before)
    }

    @Test
    fun comesBackAfterAndroidEndedTheApp() {
        val pages = Pages(list)
        pages.open(settings)
        val saved = with(Pages.Saver) { SaverScope { true }.save(pages) }!!
        val restored = Pages.Saver.restore(saved)!!
        assertEquals(pages.current, restored.current)
        restored.back()
        assertEquals(list, restored.current.page)
    }
}
