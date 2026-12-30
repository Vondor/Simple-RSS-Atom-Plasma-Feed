// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.net.TestServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** The real loader, the real store and a server on this machine together. */
class WidgetRefresherTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val server = TestServer()
    private val store by lazy { WidgetStore(File(temporary.root, "widgets")) }
    private var time = 1_000L
    private val refresher by lazy { WidgetRefresher(store) { time } }

    @After
    fun close() {
        server.close()
        runBlocking { store.close() }
    }

    @Test
    fun knowsWhenThePhoneHasNoConnection() =
        runBlocking {
            suspend fun offline(vararg feeds: String): Boolean {
                store.updateSettings(1) { it.copy(feeds = feeds.toList()) }
                return refresher.load(1, "-").isPhoneOffline
            }
            assertTrue(offline("http://127.0.0.1:1/a", "http://127.0.0.1:1/b"))
            assertFalse(offline("http://127.0.0.1:1/a", server.page("/b", "", status = "500 Broken")))
            assertFalse(offline())
            assertEquals("nothing is stored", 0, store.content(1).failed.size)
        }

    @Test
    fun aFeedThatFailsLaterKeepsItsArticles() =
        runBlocking {
            val a = server.page("/a", TestServer.feed("A", "One"))
            val b = server.page("/b", TestServer.feed("B", "Two"))
            store.updateSettings(1) { it.copy(feeds = listOf(a, b)) }
            assertEquals(listOf("One", "Two"), refresher.refresh(1, "-")!!.articles.map { it.title })

            time = 2_000
            server.page("/a", "", status = "500 Broken")
            server.page("/b", TestServer.feed("B", "Three"))
            val content = refresher.refresh(1, "-")!!
            assertEquals(listOf("One", "Three"), content.articles.map { it.title })
            assertEquals(LoadFailure.HttpStatus(500), content.failed.single().error)
            assertEquals(2_000L, content.lastUpdated)

            time = 3_000
            server.close()
            val offline = refresher.refresh(1, "-")!!
            assertTrue(offline.allFeedsFailed)
            assertEquals(2_000L, offline.lastUpdated)
            assertEquals(content.articles, offline.articles)
            assertEquals(offline, store.content(1))
        }

    @Test
    fun withoutFeedsNothingIsLoadedOrKept() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = emptyList()) }
            val content = refresher.refresh(1, "-")!!
            assertEquals(0, content.feedCount)
            assertFalse(content.allFeedsFailed)
            assertNull(content.lastUpdated)
        }

    @Test
    fun aWidgetRemovedWhileLoadingStaysRemoved() =
        runBlocking {
            val removing =
                WidgetRefresher(store, load = { urls, _ ->
                    store.remove(1)
                    urls.associateWith { FeedResult.Loaded(emptyList()) }
                })
            assertNull(removing.refresh(1, "-"))
            assertEquals(0, File(temporary.root, "widgets").list()!!.size)
        }

    @Test
    fun aCancelledRefreshStoresNothing() =
        runBlocking {
            val a = server.page("/a", TestServer.feed("A", "One"))
            store.updateSettings(1) { it.copy(feeds = listOf(a, server.silent("/silent"))) }
            val before = store.content(1)
            val refresh = launch(Dispatchers.Default) { refresher.refresh(1, "-") }
            while (server.requests.size < 2) delay(10)
            refresh.cancelAndJoin()
            assertEquals(before, store.content(1))
            assertTrue(server.hungUp("/silent", 3_000))
        }
}
