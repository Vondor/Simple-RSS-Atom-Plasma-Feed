// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is asked for and which redirects are followed; https cases need no server here. */
class FeedAddressTest {
    private val from = requestUrl("https://example.org/a/feed?x=1")!!

    @Test
    fun redirectsStayOnTheWeb() {
        assertEquals("http://example.org/a/feed", redirectTarget(from, "http://example.org/a/feed").toString())
        assertEquals("https://news.example/", redirectTarget(from, " https://news.example ").toString())
        assertEquals("https://news.example/b", redirectTarget(from, "//news.example/b").toString())
        assertEquals("https://example.org/b", redirectTarget(from, "../b").toString())
        assertEquals("https://example.org/a/feed?y=2", redirectTarget(from, "?y=2").toString())
        for (target in listOf(
            null,
            "",
            " ",
            "file:///etc/hosts",
            "ftp://example.org/",
            "jar:https://example.org/a!/b",
        )) {
            assertNull(target, redirectTarget(from, target))
        }
    }

    @Test
    fun addressesAreSentInAscii() {
        assertEquals("https://xn--mller-kva.example/", requestUrl("https://müller.example").toString())
        assertEquals("http://example.org:8080/?a=%20b", requestUrl("http://example.org:8080?a= b#c").toString())
        assertEquals("http://[::1]:80/%41", requestUrl("http://[::1]:80/%41").toString())
        assertNull(requestUrl("example.org/feed"))
        assertNull(requestUrl("mailto:someone@example.org"))
    }
}
