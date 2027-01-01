// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core

import io.github.vondor.simplerssfeed.core.feed.FeedParser
import io.github.vondor.simplerssfeed.core.input.JsRegex
import io.github.vondor.simplerssfeed.core.list.ArticleList
import io.github.vondor.simplerssfeed.core.model.Article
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

    @Test(timeout = 120_000)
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
                "<link a>",
                "<link rel=>",
                "<link href=\">",
                "<link href='a'>",
                "<link rel='alternate'>",
                "<link href='a' x='>",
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

    @Test(timeout = 120_000)
    fun hiddenPatternsDoNotHang() {
        val letters = "ab".repeat(10_000)
        val cases =
            listOf(
                "^(\\w+\\s?)*$" to "The quick brown foxes jumped over the lazy dogs today!",
                "(a+)+$" to "a".repeat(29) + "!",
                "(a+)+$" to "a".repeat(20_000) + "!",
                "foo.*bar" to "foo".repeat(6_666),
                "(a|b)*c" to letters,
                // With lookaheads and references a search cannot remember what it tried.
                "^(?!x)(\\w+\\s?)*$" to "The quick brown foxes jumped over the lazy dogs today!",
                "(a|b)*\\1c" to letters,
                "(a?b?[^x]?)".repeat(700) + "x" to letters,
            )
        for ((pattern, title) in cases) {
            val articles = List(500) { Article("$it $title", "S!", null, "", "$it") }
            assertEquals(500, mergeInTime(pattern.take(30), articles, listOf(pattern)))
        }
        val articles = List(500) { Article("$it $letters", "S!", null, "", "$it") }
        assertEquals(500, mergeInTime("20 patterns", articles, List(20) { "(a|b|c)*\\w*#$it" }, 8_000))
        for ((pattern, title) in listOf("foo.*bar" to "foo".repeat(33_333), "(a|b)*c" to "ab".repeat(1_000_000))) {
            mergeInTime("$pattern, one title", listOf(Article(title, "S!", null, "", "")), listOf(pattern))
        }
    }

    @Test
    fun aHostileFeedDoesNotStopOrdinaryPatterns() {
        val hostile = List(500) { Article("$it " + "ab".repeat(10_000), "S!", null, "", "$it") }
        val ad = Article("Ten chairs you will like (sponsored)", "S!", null, "", "ad")
        assertEquals(500, ArticleList.merge(hostile + ad, listOf("(a|b)*\\1c", "\\bsponsored\\b")).size)
    }

    /** Ordinary use must stay far below the limit of steps, or a title would be shown by mistake. */
    @Test
    fun ordinaryPatternsStayWithinTheLimit() {
        val words = List(300) { "word$it" }.joinToString("|")
        val title = "A long headline of an ordinary article, with a part behind the colon: ".repeat(3)
        assertEquals(true, JsRegex.compile("\\b($words|sponsored)\\b")!!.containsMatchIn(title + "sponsored"))
        val articles =
            List(2_000) { Article("$it ${title.take(90)}", "S!", null, "", "$it") } +
                Article("x99y", "S!", null, "", "x")
        assertEquals(2_000, mergeInTime("50 patterns, 2,000 articles", articles, List(50) { "^.*x${it + 50}y" }))
    }

    /** The limit grows with the list, so the last article is hidden like the first. */
    @Test
    fun ordinaryPatternsWorkToTheEndOfALongList() {
        val title = "A headline of ordinary length about a garden, a bridge and three old chairs: part"
        val articles =
            List(5_000) { Article("$title $it", "S!", null, "", "$it") } +
                Article("$title sponsored", "S!", null, "", "ad")
        val words = List(200) { "hidden$it" } + "sponsored"
        assertEquals(5_000, mergeInTime("200 words, 5,000 articles", articles, words))
        val both = List(5) { "(?=.*chairs)(?=.*hidden$it)" } + "(?=.*chairs)(?=.*sponsored)"
        // Unusual patterns that look through the title once for each of its places: slow, but still right.
        assertEquals(1_000, mergeInTime("6 lookaheads, 1,000 articles", articles.takeLast(1_001), both, 8_000))
    }

    /** What nobody types must not fill the memory either. */
    @Test
    fun anAbsurdlyLongPatternIsInvalid() {
        assertEquals(null, JsRegex.compile("[^a]".repeat(50_000)))
        assertEquals(false, JsRegex.compile("[^a]".repeat(1_250))!!.containsMatchIn("short"))
    }

    /** Every article holds the title of its feed as its source. */
    @Test
    fun aVeryLongFeedTitleIsNotCopied() {
        val source = "x".repeat(1_900_000)
        val articles = List(100) { Article("$it", source, null, "", "") }
        assertEquals(100, mergeInTime("long feed title", articles, listOf("zz")))
        val start = System.nanoTime()
        assertEquals(100, ArticleList.search(articles, "x").size)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 500)
    }

    private fun mergeInTime(
        name: String,
        articles: List<Article>,
        patterns: List<String>,
        allowedMs: Long = 2_000,
    ): Int {
        val start = System.nanoTime()
        val shown = ArticleList.merge(articles, patterns)
        val ms = (System.nanoTime() - start) / 1_000_000
        println("$name: ${articles.size} articles, ${shown.size} shown, $ms ms")
        assertTrue("$name took $ms ms", ms < allowedMs)
        return shown.size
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
