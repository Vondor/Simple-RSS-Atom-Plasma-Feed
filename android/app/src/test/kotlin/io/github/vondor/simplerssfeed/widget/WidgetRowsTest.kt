// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import io.github.vondor.simplerssfeed.core.model.Article
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetRowsTest {
    @Test
    fun pagesCoverEveryRowOnceAndStayBelowTheLimit() {
        val sizes = List(2_000) { 300 + it % 700 }
        val pages = WidgetPages.split(sizes, 100_000)
        assertEquals(sizes.indices.toList(), pages.flatten())
        assertTrue(pages.all { page -> page.sumOf { sizes[it] } <= 100_000 })
    }

    @Test
    fun noRowsAreOneEmptyPageAndAHugeRowGetsItsOwn() {
        assertEquals(listOf(0 until 0), WidgetPages.split(emptyList(), 10))
        assertEquals(listOf(0..0, 1..1, 2..2), WidgetPages.split(listOf(5, 50, 5), 10))
    }

    @Test
    fun exactlyFullIsStillOnePage() {
        assertEquals(listOf(0..1), WidgetPages.split(listOf(5, 5), 10))
    }

    @Test
    fun onlyWebAddressesMayOpen() {
        listOf("https://example.org", "http://example.org/a?b=c#d", "HTTPS://EXAMPLE.ORG/", "https://example.org/ä")
            .forEach { assertTrue(it, ArticleLinks.mayOpen(it)) }
        listOf(
            "",
            "example.org",
            "javascript:alert(1)",
            "intent://example.org#Intent;scheme=https;end",
            "file:///sdcard/a",
            "content://a/b",
            "ftp://example.org",
            "https:example.org",
            "https://",
            "https:///path",
            " https://example.org",
            "https://example.org/a\njavascript:b",
            "https://example.org/" + "a".repeat(8_000),
        ).forEach { assertFalse(it.take(60), ArticleLinks.mayOpen(it)) }
    }

    @Test
    fun aRowShowsSourceAndDateAndLeavesOutWhatIsMissing() {
        assertEquals("Example Daily - today", row(source = "Example Daily", date = "today").details)
        assertEquals("Example Daily", row(source = "Example Daily", date = "").details)
        assertEquals("today", row(source = "", date = "today").details)
        assertNull(row(link = "ftp://example.org").link)
    }

    @Test
    fun endlessTextsAreCutButNeverInsideACharacter() {
        assertEquals("a".repeat(300), row(title = "a".repeat(300)).title)
        assertEquals("a".repeat(299) + "…", row(title = "a".repeat(301)).title)
        assertEquals("a".repeat(298) + "…", row(title = "a".repeat(298) + "\uD83D\uDE00" + "a".repeat(9)).title)
    }

    @Test
    fun otherAlphabetsCountWithAllTheirBytes() {
        assertEquals(row(title = "abc").bytes + 6, row(title = "日本語").bytes)
    }

    private fun row(
        title: String = "",
        source: String = "",
        date: String = "",
        link: String = "https://example.org/",
    ) = ArticleRow.of(Article(title, source, null, "", link), date)
}
