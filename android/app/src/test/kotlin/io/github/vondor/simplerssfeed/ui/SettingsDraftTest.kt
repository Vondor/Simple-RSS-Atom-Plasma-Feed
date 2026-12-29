// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsDraftTest {
    private val stored = WidgetSettings("News", 30, listOf("https://news.example.org/rss"), listOf("advert"))
    private val draft = SettingsDraft(stored)

    @Test
    fun anUntouchedPageChangesNothing() = assertEquals(stored, draft.toSettings())

    @Test
    fun theSearchFieldCanBeSwitchedOff() {
        assertTrue(draft.showSearch)
        assertEquals(stored.copy(showSearch = false), draft.copy(showSearch = false).toSettings())
        assertFalse(SettingsDraft(stored.copy(showSearch = false)).showSearch)
    }

    @Test
    fun theIntervalStaysWithinItsLimits() {
        val cases = mapOf("5" to 15, "0" to 15, "15" to 15, "16" to 16, "1440" to 1440, "1441" to 1440, "9999" to 1440)
        cases.forEach { (typed, minutes) ->
            assertEquals(typed, minutes, draft.withMinutes(typed).toSettings().refreshMinutes)
        }
        assertEquals("99999", draft.withMinutes("9999999999").minutesTyped)
    }

    @Test
    fun anEmptyIntervalKeepsTheOneBefore() {
        val emptied = draft.withMinutes("3").withMinutes("")
        assertEquals("", emptied.minutesTyped)
        assertEquals("30", emptied.withMinutesInRange().minutesTyped)
        assertEquals(30, emptied.toSettings().refreshMinutes)
    }

    @Test
    fun onlyDigitsCanBeTyped() = assertEquals("45", draft.withMinutes("-4,5 min").minutesTyped)

    @Test
    fun theButtonsStepByOneWithinTheLimits() {
        assertEquals("31", draft.withMinutesChanged(1).minutesTyped)
        assertEquals("15", draft.withMinutes("15").withMinutesChanged(-1).minutesTyped)
        assertEquals("1440", draft.withMinutes("1440").withMinutesChanged(1).minutesTyped)
        assertEquals("16", draft.withMinutes("5").withMinutesChanged(1).minutesTyped)
    }

    @Test
    fun anAddressWithoutASchemeGetsHttps() {
        val added = draft.copy(newFeed = " garden.example.org/atom.xml ").withNewFeedAdded()
        assertEquals("https://garden.example.org/atom.xml", added.feeds.last())
        assertEquals("", added.newFeed)
    }

    @Test
    fun wrongAddressesAreNotAdded() =
        listOf("kde", "ftp://files.example.org/feed", "news.example.org/my feed").forEach {
            val typed = draft.copy(newFeed = it)
            assertTrue(it, typed.newFeedIsWrong)
            assertEquals(it, typed, typed.withNewFeedAdded())
            assertEquals(it, stored, typed.toSettings())
        }

    @Test
    fun aKnownAddressIsNotAddedTwice() {
        val typed = draft.copy(newFeed = "news.example.org/rss")
        assertTrue(typed.newFeedIsKnown)
        assertFalse(typed.newFeedIsWrong)
        assertEquals(draft, typed.withNewFeedAdded())
        assertEquals(stored, typed.toSettings())
    }

    @Test
    fun whatIsTypedButNotAddedCountsAsAdded() {
        val left = draft.copy(newFeed = "garden.example.org/atom.xml", newPattern = "C++").toSettings()
        assertEquals(stored.feeds + "https://garden.example.org/atom.xml", left.feeds)
        assertEquals(listOf("advert", "C\\+\\+"), left.hiddenPatterns)
    }

    @Test
    fun hiddenWordsAreAddedOnceAndNeverEmpty() {
        assertEquals(draft, draft.copy(newPattern = "advert").withNewPatternAdded())
        assertEquals(draft, draft.copy(newPattern = "  ").withNewPatternAdded())
    }
}
