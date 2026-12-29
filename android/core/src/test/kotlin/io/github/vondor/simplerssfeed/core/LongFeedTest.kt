// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core

import io.github.vondor.simplerssfeed.core.feed.FeedParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The longest feed the app reads, whole and broken: none may hold up a refresh. */
class LongFeedTest {
    private val fullLength = FeedParser.MAX_FEED_CHARS

    @Test
    fun readsAFeedOfFullLengthInTime() {
        val item =
            "<item><title>News &amp; <![CDATA[<b>more</b>]]></title><link>https://example.org/1</link>" +
                "<description>${"Text &lt;p&gt; ".repeat(
                    1500,
                )}</description><pubDate>Tue, 17 Nov 2026 10:00:00 GMT</pubDate></item>"
        val articles = parseInTime("full feed", "<rss><channel><title>F</title>" + fill(item))
        assertEquals(fullLength / item.length, articles)
    }

    @Test
    fun readsManySmallArticlesInTime() {
        val feed = fill("<item><title>a</title><guid>x</guid></item>")
        assertEquals(FeedParser.MAX_ITEMS_PER_FEED, parseInTime("small articles", feed))
    }

    @Test
    fun brokenFeedsDoNotHang() {
        val pieces =
            listOf(
                "<item ",
                "<item>",
                "<item><entry>",
                "<items>",
                "<title>",
                "<link ",
                "<link>",
                "<image>",
                "<guid ",
                "<link rel=\"alternate\" ",
                "<link href='a' ",
                "href='a'",
                "<!--",
                "<![CDATA[",
                "&",
                "&amp",
                "<b",
                " ",
                "a",
                "1",
                "'",
            )
        val frames =
            listOf(
                "" to "",
                "<item>" to "</item>",
                "<item><title>" to "</title></item>",
                "<item><link " to "></item>",
                "<item><link rel='alternate' " to "></item>",
                "<item><guid " to ">http://g</guid></item>",
                "<item><pubDate>" to "</pubDate></item>",
            )
        for ((start, end) in frames) {
            for (piece in pieces) {
                parseInTime(
                    "$start$piece...$end",
                    start + fill(piece, fullLength - start.length - end.length) + end,
                    report = false,
                )
            }
        }
    }

    private fun fill(
        piece: String,
        length: Int = fullLength,
    ): String = piece.repeat(length / piece.length)

    private fun parseInTime(
        name: String,
        feed: String,
        report: Boolean = true,
    ): Int {
        val start = System.nanoTime()
        val articles = FeedParser.parse(feed, "https://example.org/feed", "No Title")
        val ms = (System.nanoTime() - start) / 1_000_000
        if (report) println("$name: ${feed.length} characters, ${articles.size} articles, $ms ms")
        assertTrue("$name took $ms ms", ms < 2000)
        return articles.size
    }
}
