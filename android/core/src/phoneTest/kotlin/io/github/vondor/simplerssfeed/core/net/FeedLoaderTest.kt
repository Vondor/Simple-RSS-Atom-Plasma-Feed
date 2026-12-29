// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import io.github.vondor.simplerssfeed.core.feed.FeedParser
import io.github.vondor.simplerssfeed.core.list.FeedResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.OutputStream
import java.net.ServerSocket
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue

/**
 * Loads from a server on the same machine. Runs on the JVM and again on a
 * phone, because Android has its own HTTP code behind the same classes.
 */
class FeedLoaderTest {
    private val server = TestServer()

    @After
    fun stop() = server.close()

    @Test
    fun readsAFeed() {
        val url = server.page("/feed", TestServer.feed("News", "One", "Two"))
        assertEquals(listOf("One", "Two"), titles(url))
        val request = server.requests.single()
        assertEquals("GET /feed HTTP/1.1", request.first())
        val userAgent = request.single { it.startsWith("User-Agent:") }
        assertEquals("User-Agent: Mozilla/5.0 (compatible; SimpleRSSFeed)", userAgent)
        assertFalse(request.any { it.startsWith("Cookie") || it.startsWith("Referer") })
    }

    @Test
    fun anArticleWithoutATitleGetsTheGivenText() {
        val url = server.page("/feed", "<rss><item><link>https://example.org/1</link></item></rss>")
        assertEquals(listOf("(none)"), titles(url))
    }

    @Test
    fun onlyStatus200IsAnAnswer() {
        val feed = TestServer.feed("News", "One")
        for (status in listOf("201 Created", "206 Partial Content", "304 Not Modified", "401 No", "404 No", "500 No")) {
            val body = if (status.startsWith("304")) "" else feed
            val url = server.page("/feed", body, status = status)
            assertEquals(LoadFailure.HttpStatus(status.take(3).toInt()), failure(url))
        }
    }

    @Test
    fun aPageIsNotAFeedButAnEmptyFeedIsOne() {
        assertEquals(LoadFailure.NotAFeed, failure(server.page("/page", "<html><title>Log in</title></html>")))
        assertEquals(LoadFailure.NotAFeed, failure(server.page("/nothing", "")))
        assertEquals(emptyList<String>(), titles(server.page("/empty", TestServer.feed("News"))))
    }

    @Test
    fun aFeedOfUnknownLengthIsRead() {
        val url =
            server.page("/feed") {
                it.write(TestServer.head("200 OK") + TestServer.feed("News", "One").toByteArray())
            }
        assertEquals(listOf("One"), titles(url))
    }

    @Test
    fun aFeedInPiecesIsRead() {
        val url =
            server.page("/feed") { out ->
                out.write(TestServer.head("200 OK", "Transfer-Encoding: chunked"))
                for (piece in TestServer.feed("News", "One").chunked(7)) out.chunk(piece.toByteArray())
                out.chunk(ByteArray(0))
            }
        assertEquals(listOf("One"), titles(url))
    }

    @Test
    fun anAnswerThatBreaksOffIsAFailure() {
        val url =
            server.page("/feed") { out ->
                out.write(TestServer.head("200 OK", "Transfer-Encoding: chunked"))
                out.chunk(TestServer.feed("News", "One").toByteArray())
            }
        assertEquals(LoadFailure.NoConnection, failure(url))
        val shorter =
            server.page("/shorter") { out ->
                out.write(
                    TestServer.head("200 OK", "Content-Length: 5000") + TestServer.feed("News", "One").toByteArray(),
                )
            }
        assertEquals(LoadFailure.NoConnection, failure(shorter))
    }

    @Test
    fun followsRedirects() {
        server.page("/new/feed", TestServer.feed("News", "One"))
        for (status in listOf(301, 302, 303, 307, 308)) {
            assertEquals(listOf("One"), titles(server.redirect("/old", server.url("/new/feed"), "$status Moved")))
        }
        assertEquals(listOf("One"), titles(server.redirect("/new/relative", "feed")))
        assertEquals(listOf("One"), titles(server.redirect("/absolute", "/new/feed")))
    }

    @Test
    fun refusesOtherRedirects() {
        val targets =
            listOf("file:///etc/hosts", "ftp://example.org/feed", "content://settings", "javascript:alert(1)", "")
        for (target in targets) {
            assertEquals(LoadFailure.HttpStatus(302), failure(server.redirect("/old", target)))
        }
        val nowhere = server.page("/nowhere", "", status = "301 Moved")
        assertEquals(LoadFailure.HttpStatus(301), failure(nowhere))
    }

    @Test
    fun stopsAtARedirectLoop() {
        val url = server.redirect("/loop", "/loop")
        assertEquals(LoadFailure.HttpStatus(302), failure(url))
        assertEquals(15, server.requests.size)
    }

    @Test
    fun aRedirectChainAtTheLimitIsFollowed() {
        for (i in 1..14) server.redirect("/$i", "/${i + 1}")
        server.page("/15", TestServer.feed("News", "One"))
        assertEquals(listOf("One"), titles(server.url("/1")))
        server.redirect("/0", "/1")
        assertEquals(LoadFailure.HttpStatus(302), failure(server.url("/0")))
    }

    @Test
    fun noServerIsNoConnection() {
        val port = ServerSocket(0).use { it.localPort }
        assertEquals(LoadFailure.NoConnection, failure("http://127.0.0.1:$port/feed"))
        assertEquals(LoadFailure.NoConnection, failure("http://nowhere.invalid/feed"))
        for (address in listOf("", "feed", "file:///etc/hosts", "http://", "http://127.0.0.1:99999/")) {
            assertEquals(address, LoadFailure.NoConnection, failure(address))
        }
    }

    @Test
    fun anAnswerThatIsNoHttpIsNoConnection() {
        assertEquals(LoadFailure.NoConnection, failure(server.page("/closed") { }))
    }

    @Test
    fun aSilentServerRunsOutOfTimeAndIsLeft() {
        val url = server.silent("/silent")
        assertEquals(LoadFailure.NoAnswer, failure(url, 700.milliseconds))
        assertTrue(server.hungUp("/silent", 3_000))
    }

    @Test
    fun oneByteAtATimeRunsOutOfTimeAndIsLeft() {
        val url = server.slow("/slow", TestServer.feed("News", "One"), 100)
        val (failure, time) = measureTimedValue { failure(url, 1.seconds) }
        assertEquals(LoadFailure.NoAnswer, failure)
        assertTrue("took $time", time < 2.seconds)
        assertTrue(server.hungUp("/slow", 3_000))
    }

    @Test
    fun aServerThatStopsHalfwayRunsOutOfTimeAndIsLeft() {
        for (header in listOf("Content-Length: 5000", "Transfer-Encoding: chunked", "X: y")) {
            val url =
                server.page("/half") { out ->
                    out.write(TestServer.head("200 OK", header))
                    out.chunk(TestServer.feed("News", "One").toByteArray())
                    Thread.sleep(60_000)
                }
            val (failure, time) = measureTimedValue { failure(url, 1.seconds) }
            assertEquals(header, LoadFailure.NoAnswer, failure)
            assertTrue("took $time", time < 2.seconds)
            assertTrue(header, server.hungUp("/half", 3_000))
        }
    }

    @Test
    fun theTimeCountsForAllRedirectsTogether() {
        for (i in 1..5) {
            server.page("/$i") { out ->
                Thread.sleep(400)
                out.write(TestServer.head("302 Found", "Location: /${i + 1}", "Content-Length: 0"))
            }
        }
        server.page("/6", TestServer.feed("News", "One"))
        assertEquals(LoadFailure.NoAnswer, failure(server.url("/1"), 1.seconds))
    }

    @Test
    fun aDeadFeedDoesNotHoldUpTheOthers() {
        val good = (1..3).map { server.page("/$it", TestServer.feed("Feed$it", "Title$it")) }
        val dead = server.slow("/dead", TestServer.feed("Dead", "One"), 1_000)
        val (results, time) =
            measureTimedValue { runBlocking { FeedLoader().load(good + dead, "(none)") } }
        assertEquals(good + dead, results.keys.toList())
        assertEquals(listOf("Title1", "Title2", "Title3"), good.flatMap { titlesOf(results.getValue(it)) })
        assertEquals(FeedResult.Failed(LoadFailure.NoAnswer), results.getValue(dead))
        assertTrue("took $time", time in 14.seconds..17.seconds)
    }

    @Test
    fun endlessHeadersDoNotLoseTheOthers() {
        val endless =
            server.page("/endless") { out ->
                out.write("HTTP/1.1 200 OK\r\n".toByteArray())
                val line = "X-Filler: ${"x".repeat(1_000)}\r\n".toByteArray()
                while (true) out.write(line)
            }
        val good = server.page("/good", TestServer.feed("News", "One"))
        val results = runBlocking { FeedLoader(2.seconds).load(listOf(endless, good), "(none)") }
        assertTrue(results[endless] is FeedResult.Failed)
        assertEquals(listOf("One"), titlesOf(results.getValue(good)))
    }

    @Test
    fun allFeedsLoadAtTheSameTime() {
        val urls =
            (1..100).map { i ->
                server.page("/$i") { out ->
                    Thread.sleep(500)
                    out.write(TestServer.head("200 OK") + TestServer.feed("F$i", "T$i").toByteArray())
                }
            }
        val (results, time) = measureTimedValue { runBlocking { FeedLoader().load(urls, "(none)") } }
        assertEquals((1..100).map { "T$it" }, results.values.flatMap(::titlesOf))
        assertTrue("took $time", time < 8.seconds)
    }

    @Test
    fun cancellingEndsTheConnections() {
        val urls = listOf(server.silent("/silent"), server.slow("/slow", TestServer.feed("News", "One"), 200))
        val time =
            runBlocking {
                val loading = launch(Dispatchers.Default) { FeedLoader().load(urls, "(none)") }
                while (server.requests.size < 2) delay(10)
                delay(300)
                measureTimedValue { loading.cancelAndJoin() }.duration
            }
        assertTrue("took $time", time < 1.seconds)
        assertTrue(server.hungUp("/silent", 3_000))
        assertTrue(server.hungUp("/slow", 3_000))
    }

    @Test
    fun aHugeFeedIsReadToTheLimitOnly() {
        val item = "<item><title>T</title><description>${"x".repeat(50_000)}</description></item>"
        // 3 million characters, and then the server never ends.
        val url =
            server.page("/huge") { out ->
                out.write(TestServer.head("200 OK"))
                out.write(("<rss><title>News</title>" + item.repeat(60)).toByteArray())
                while (true) out.write(ByteArray(8192) { 'x'.code.toByte() })
            }
        assertEquals(FeedParser.MAX_FEED_CHARS / item.length, titles(url).size)
        assertTrue(server.hungUp("/huge", 3_000))
    }

    @Test
    fun packedFeedsAreUnpacked() {
        val body = TestServer.gzip(TestServer.feed("News", "Grüße"))
        assertEquals(listOf("Grüße"), titles(server.page("/gzip", body, "Content-Encoding: gzip")))
        assertEquals(listOf("Grüße"), titles(server.page("/x-gzip", body, "Content-Encoding: X-GZIP")))
        val broken = server.page("/broken", "no gzip", "Content-Encoding: gzip")
        assertEquals(LoadFailure.NoConnection, failure(broken))
    }

    @Test
    fun aPackedFeedThatUnpacksToTooMuchStopsAtTheLimit() {
        val item = "<item><title>T</title><description>${"x".repeat(50_000)}</description></item>"
        val body = TestServer.gzip("<rss>" + item.repeat(1_000))
        val url = server.page("/bomb", body, "Content-Encoding: gzip")
        assertEquals(FeedParser.MAX_FEED_CHARS / item.length, titles(url).size)
    }

    @Test
    fun readsTheServersCharacterSet() {
        val latin = Charsets.ISO_8859_1
        val feed = TestServer.feed("News", "Grüße")

        fun title(
            body: ByteArray,
            contentType: String,
        ) = titles(server.page("/feed", body, "Content-Type: $contentType")).single()

        assertEquals("Grüße", title(feed.toByteArray(latin), "text/xml; charset=ISO-8859-1"))
        assertEquals("Grüße", title(feed.toByteArray(latin), "text/xml;Charset=\"iso-8859-1\"; x=y"))
        // The server wins over the declaration.
        val declared = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>$feed"
        assertEquals("Grüße", title(declared.toByteArray(), "text/xml; charset=utf-8"))
        assertEquals("Grüße", title(declared.toByteArray(latin), "text/xml"))
        assertEquals("Grüße", title(declared.toByteArray(latin), "text/xml; charset=unknown-9"))
        assertEquals("Grüße", title(declared.replace('"', '\'').toByteArray(latin), "text/xml"))
        // Without any hint it is UTF-8.
        assertEquals("Grüße", title(feed.toByteArray(), "text/xml"))
        assertEquals("Grüße", title("<?xml version='1.0' encoding='no such'?>$feed".toByteArray(), "text/xml"))
        assertEquals("Grüße", title("<?xml version='1.0' encoding='utf-16'?>$feed".toByteArray(), "text/xml"))
    }

    @Test
    fun readsTheByteOrderMark() {
        val declared = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + TestServer.feed("News", "Grüße")
        val marked = "\uFEFF" + declared
        assertEquals(listOf("Grüße"), titles(server.page("/8", marked.toByteArray())))
        assertEquals(listOf("Grüße"), titles(server.page("/16le", marked.toByteArray(Charsets.UTF_16LE))))
        assertEquals(listOf("Grüße"), titles(server.page("/16be", marked.toByteArray(Charsets.UTF_16BE))))
        assertEquals(listOf("Grüße"), titles(server.page("/none", declared.toByteArray(Charsets.UTF_16LE))))
        val named = "Content-Type: text/xml; charset=utf-16"
        assertEquals(listOf("Grüße"), titles(server.page("/named", marked.toByteArray(Charsets.UTF_16LE), named)))
    }

    @Test
    fun addressesWithSpecialCharactersAreEncoded() {
        server.page("/k%C3%B6ln%7C1?q=%22a%22", TestServer.feed("News", "One"))
        assertEquals(listOf("One"), titles(server.url("/köln|1?q=%22a\"#part")))
        assertEquals("GET /k%C3%B6ln%7C1?q=%22a%22 HTTP/1.1", server.requests.single().first())
    }

    private fun load(
        url: String,
        timeout: Duration = 10.seconds,
    ): FeedResult<LoadFailure> = runBlocking { FeedLoader(timeout).load(listOf(url), "(none)").getValue(url) }

    private fun titles(url: String): List<String> = titlesOf(load(url))

    private fun titlesOf(result: FeedResult<LoadFailure>): List<String> =
        when (result) {
            is FeedResult.Loaded -> result.articles.map { it.title }
            is FeedResult.Failed -> throw AssertionError("failed: ${result.error}")
        }

    private fun failure(
        url: String,
        timeout: Duration = 10.seconds,
    ): LoadFailure =
        when (val result = load(url, timeout)) {
            is FeedResult.Loaded -> throw AssertionError("loaded ${result.articles.size} articles")
            is FeedResult.Failed -> result.error
        }

    private fun OutputStream.chunk(bytes: ByteArray) {
        write("${bytes.size.toString(16)}\r\n".toByteArray() + bytes + "\r\n".toByteArray())
        flush()
    }
}
