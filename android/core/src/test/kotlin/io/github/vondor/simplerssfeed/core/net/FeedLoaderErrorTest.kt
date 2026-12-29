// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import io.github.vondor.simplerssfeed.core.feed.FeedParser
import io.github.vondor.simplerssfeed.core.list.FeedResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.seconds

class FeedLoaderErrorTest {
    @Test
    fun aFeedThatBreaksTheReaderDoesNotLoseTheOthers() {
        TestServer().use { server ->
            val urls = listOf("stack", "memory", "odd", "good").map { server.page("/$it", TestServer.feed(it, "One")) }
            val loader =
                FeedLoader(15.seconds) { text, url, noTitle ->
                    when (url) {
                        urls[0] -> throw StackOverflowError(url)
                        urls[1] -> throw OutOfMemoryError(url)
                        urls[2] -> error(url)
                        else -> FeedParser.parse(text, url, noTitle)
                    }
                }
            val results = runBlocking { loader.load(urls, "(none)") }
            urls.take(3).forEach { assertEquals(FeedResult.Failed(LoadFailure.NotAFeed), results[it]) }
            assertTrue(results[urls[3]] is FeedResult.Loaded)
        }
    }
}
