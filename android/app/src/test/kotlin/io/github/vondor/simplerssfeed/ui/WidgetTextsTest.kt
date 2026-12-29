// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class WidgetTextsTest {
    @Test
    fun aWidgetWithoutATitleIsNamedAfterItsFeeds() {
        assertEquals(
            "news.example.org, garden.example.org",
            feedHosts(
                listOf(
                    "https://www.news.example.org/rss",
                    "http://news.example.org/sport?a=/b",
                    "https://user:word@garden.example.org#top",
                ),
            ),
        )
        assertEquals("", feedHosts(emptyList()))
    }

    @Test
    fun theDayIsTheOneOnThePhone() {
        val evening = Instant.parse("2026-12-28T23:30:00Z").toEpochMilli()
        val night = Instant.parse("2026-12-29T00:10:00Z").toEpochMilli()
        assertEquals(false, isSameDay(evening, night, ZoneId.of("UTC")))
        assertEquals(true, isSameDay(evening, night, ZoneId.of("Europe/Berlin")))
    }
}
