// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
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

    private val three =
        SettingsDraft(stored.copy(feeds = listOf("a", "b", "c").map { "https://$it.example.org/rss" }))

    private fun SettingsDraft.typing(text: String) = copy(feedEdit = feedEdit?.copy(text = text))

    @Test
    fun aChangedFeedKeepsItsPlace() {
        val edited = three.withFeedEditAt(1).typing(" new.example.org/atom ").withFeedEditDone()
        assertEquals(listOf(three.feeds[0], "https://new.example.org/atom", three.feeds[2]), edited.feeds)
        assertEquals(null, edited.feedEdit)
    }

    @Test
    fun aFeedCannotBecomeWrongEmptyOrTheSameAsAnother() {
        listOf("kde", "", "c.example.org/rss").forEach {
            val typed = three.withFeedEditAt(1).typing(it)
            assertEquals(it, typed, typed.withFeedEditDone())
            assertEquals(it, three.feeds, typed.toSettings().feeds)
        }
        assertTrue(three.withFeedEditAt(1).typing("c.example.org/rss").editedFeedIsKnown)
        assertTrue(three.withFeedEditAt(1).typing("kde").editedFeedIsWrong)
        assertFalse(three.withFeedEditAt(1).editedFeedIsKnown)
        assertFalse(three.editedFeedIsWrong)
    }

    @Test
    fun aChangeStillOpenCountsWhenThePageIsLeftOrAnotherBegins() {
        val typed = three.withFeedEditAt(0).typing("new.example.org/atom")
        assertEquals("https://new.example.org/atom", typed.toSettings().feeds[0])
        val next = typed.withFeedEditAt(2)
        assertEquals("https://new.example.org/atom", next.feeds[0])
        assertEquals(EntryEdit(2, "https://c.example.org/rss"), next.feedEdit)
        assertEquals(
            three.feeds,
            three
                .withFeedEditAt(0)
                .typing("kde")
                .withFeedEditAt(2)
                .feeds,
        )
    }

    @Test
    fun removingAnotherFeedKeepsTheOpenChangeAtItsEntry() {
        val typed = three.withFeedEditAt(1).typing("new.example.org/atom")
        val expected = "https://new.example.org/atom"
        assertEquals(listOf(expected, three.feeds[2]), typed.withoutFeed(0).toSettings().feeds)
        assertEquals(listOf(three.feeds[0], expected), typed.withoutFeed(2).toSettings().feeds)
    }

    @Test
    fun hiddenWordsCanBeChanged() {
        val two = draft.copy(hiddenPatterns = listOf("advert", "C\\+\\+"))

        fun changed(to: String) =
            two
                .withPatternEditAt(0)
                .copy(patternEdit = EntryEdit(0, to))
                .toSettings()
                .hiddenPatterns
        assertEquals(listOf("F\\+\\+", "C\\+\\+"), changed("F++"))
        assertEquals(two.hiddenPatterns, changed("  "))
        assertEquals(two.hiddenPatterns, changed("C++"))
        assertEquals(two.hiddenPatterns, two.withPatternEditAt(1).toSettings().hiddenPatterns)
    }

    @Test
    fun hiddenWordsAreAddedOnceAndNeverEmpty() {
        assertEquals(draft, draft.copy(newPattern = "advert").withNewPatternAdded())
        assertEquals(draft, draft.copy(newPattern = "  ").withNewPatternAdded())
    }
}
