// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.log

import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.FeedLoader
import io.github.vondor.simplerssfeed.core.net.TestServer
import io.github.vondor.simplerssfeed.data.WidgetRefresher
import io.github.vondor.simplerssfeed.data.WidgetStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDateTime

/** With the real loader and a server on this machine. */
class LogEntryTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val secret = "geheim-4711"
    private val server = TestServer()
    private val store by lazy { WidgetStore(File(temporary.root, "widgets")) }
    private val log by lazy { RefreshLog(File(temporary.root, "log.json")) }
    private var time = LocalDateTime.of(2026, 12, 30, 18, 5, 9)
    private val entry by lazy { LogEntry(log, "1", "widget 7, planned") { time } }

    @After
    fun close() {
        server.close()
        runBlocking { store.close() }
    }

    private fun load(vararg feeds: String) =
        runBlocking {
            store.updateSettings(7) { WidgetSettings(feeds = feeds.toList()) }
            WidgetRefresher(store, FeedLoader(report = entry)::load).load(7, "-")
        }

    @Test
    fun saysHowEveryFeedWent() {
        entry.started(listOf("screen off", "network (mobile)"))
        assertEquals(
            "2026-12-30 18:05:09 widget 7, planned\nscreen off\nnetwork (mobile)\nrunning, or ended by Android",
            log.entries().single(),
        )
        val loaded =
            load(
                server.page("/$secret/good", TestServer.feed("News $secret", "One $secret", "Two")),
                server.page("/$secret/500", "", status = "500 $secret"),
                server.page("/$secret/page", "<html>$secret</html>"),
                "http://127.0.0.1:1/$secret",
                "http://$secret.invalid/",
                "http://[$secret/",
            )
        assertFalse(loaded.isPhoneOffline)
        entry.loaded(loaded)
        time = time.plusSeconds(2)
        entry.finished("done", listOf("screen off", "network none"))

        val text = log.entries().single()
        assertFalse(text, secret in text)
        assertEquals(
            """
            2026-12-30 18:05:09 widget 7, planned
            screen off
            network (mobile)
            feed 1: 2 articles
            feed 2: HTTP status 500
            feed 3: not a feed
            feed 4: no connection (ConnectException)
            feed 5: no connection (UnknownHostException)
            feed 6: no connection (not an address)
            at the end: network none
            18:05:11 done
            """.trimIndent(),
            text.replace(Regex(" after \\d+\\.\\d s"), ""),
        )
        assertEquals(6, Regex(" after \\d+\\.\\d s").findAll(text).count())
    }

    @Test
    fun knowsWhenThePhoneHasNoConnection() {
        assertTrue(load("http://127.0.0.1:1/a", "http://127.0.0.1:1/b").isPhoneOffline)
        assertFalse(load("http://127.0.0.1:1/a", server.page("/b", "", status = "500 Broken")).isPhoneOffline)
        assertFalse(load().isPhoneOffline)
    }
}
