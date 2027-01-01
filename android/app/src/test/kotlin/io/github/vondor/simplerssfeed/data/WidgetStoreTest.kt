// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import io.github.vondor.simplerssfeed.core.list.FailedFeed
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WidgetStoreTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private lateinit var folder: File
    private lateinit var store: WidgetStore

    private val a = "https://a.example/feed"
    private val b = "https://b.example/feed"
    private val article = Article("Grüße \"1\"", "News", 1_000, "", "https://example.org/1")
    private val undated = Article("2", "News", null, "some day", "")

    @Before
    fun open() {
        folder = File(temporary.root, "widgets")
        store = WidgetStore(folder)
    }

    @After
    fun close() = runBlocking { store.close() }

    private fun reopen() {
        close()
        store = WidgetStore(folder)
    }

    private suspend fun refresh(
        widgetId: Int,
        vararg results: Pair<String, FeedResult<LoadFailure>>,
        now: Long = 5_000,
    ) = store.storeRefresh(widgetId, results.map { it.first }, results.toMap(), now)

    @Test
    fun aNewWidgetHasTheDefaultsAndWritesThemDown() =
        runBlocking {
            assertEquals(WidgetSettings(), store.settings(7))
            assertEquals(
                """{"formatVersion":1,"title":"","refreshMinutes":15,""" +
                    """"feeds":["https://kde.org/announcements/index.xml"],"hiddenPatterns":[],""" +
                    """"showSearch":true}""",
                File(folder, "7/settings.json").readText(),
            )
            assertEquals(emptyList<Article>(), store.content(7).articles)
        }

    @Test
    fun widgetsKeepTheirOwnSettingsAcrossARestart() =
        runBlocking {
            val first = WidgetSettings("First", 30, listOf(a, b), listOf("C\\+\\+"), showSearch = false)
            val second = WidgetSettings("Second", 1440, emptyList(), emptyList())
            assertEquals(first, store.updateSettings(1) { first })
            store.updateSettings(2) { second }
            reopen()
            assertEquals(first, store.settings(1))
            assertEquals(second, store.settings(2))
            assertEquals(WidgetSettings(), store.settings(3))
        }

    /** The exact text that the app wrote before there was a switch for the search field. */
    @Test
    fun aFileFromBeforeTheSearchSwitchIsReadAndKeepsEverything() =
        runBlocking {
            val file = File(folder, "1/settings.json")
            file.parentFile!!.mkdirs()
            file.writeText(
                """{"formatVersion":1,"title":"Old","refreshMinutes":45,"feeds":["$a"],"hiddenPatterns":["advert"]}""",
            )
            val old = WidgetSettings("Old", 45, listOf(a), listOf("advert"), showSearch = true)
            assertEquals(old, store.settings(1))
            assertFalse(File(file.path + ".bad").exists())
            store.updateSettings(1) { it.copy(showSearch = false) }
            reopen()
            assertEquals(old.copy(showSearch = false), store.settings(1))
            assertEquals(false, store.content(1).showSearch)
        }

    @Test
    fun theIntervalStaysWithinItsLimits() =
        runBlocking {
            assertEquals(15, store.updateSettings(1) { it.copy(refreshMinutes = 5) }.refreshMinutes)
            assertEquals(1440, store.updateSettings(1) { it.copy(refreshMinutes = 9_999) }.refreshMinutes)
        }

    @Test
    fun articlesAndFailuresSurviveARestart() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = listOf(a, b)) }
            val failure = FeedResult.Failed(LoadFailure.HttpStatus(404))
            val shown = refresh(1, a to FeedResult.Loaded(listOf(article, undated)), b to failure)!!
            assertEquals(listOf(article, undated), shown.articles)
            assertEquals(5_000L, shown.lastUpdated)
            assertEquals(listOf(FailedFeed(b, LoadFailure.HttpStatus(404))), shown.failed)
            reopen()
            assertEquals(shown, store.content(1))
        }

    @Test
    fun everyReasonIsStored() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = listOf(a)) }
            val reasons =
                listOf(
                    LoadFailure.NoAnswer,
                    LoadFailure.NoConnection,
                    LoadFailure.NotAFeed,
                    LoadFailure.HttpStatus(500),
                )
            for (reason in reasons) {
                refresh(1, a to FeedResult.Failed(reason))
                reopen()
                val content = store.content(1)
                assertEquals(listOf(FailedFeed(a, reason)), content.failed)
                assertTrue(content.allFeedsFailed)
            }
        }

    @Test
    fun aRemovedFeedLosesItsArticlesOnThePhone() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = listOf(a, b)) }
            refresh(1, a to FeedResult.Loaded(listOf(article)), b to FeedResult.Loaded(listOf(undated)))
            store.updateSettings(1) { it.copy(feeds = listOf(b)) }
            assertFalse(File(folder, "1/articles.json").readText().contains("a.example"))
            assertEquals(listOf(undated), store.content(1).articles)
        }

    @Test
    fun aHiddenWordActsAtOnce() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = listOf(a)) }
            refresh(1, a to FeedResult.Loaded(listOf(article, undated)))
            store.updateSettings(1) { it.copy(hiddenPatterns = listOf("grüße")) }
            assertEquals(listOf(undated), store.content(1).articles)
            store.updateSettings(1) { it.copy(hiddenPatterns = emptyList()) }
            assertEquals(listOf(article, undated), store.content(1).articles)
        }

    @Test
    fun aRefreshOfOldSettingsIsDropped() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = listOf(a, b)) }
            val content = refresh(1, a to FeedResult.Loaded(listOf(article)))!!
            assertEquals(emptyList<Article>(), content.articles)
            assertNull(content.lastUpdated)
        }

    @Test
    fun removingAWidgetDeletesItsFolderOnly() =
        runBlocking {
            store.updateSettings(1) { it.copy(feeds = listOf(a)) }
            store.updateSettings(2) { it.copy(title = "Second") }
            refresh(1, a to FeedResult.Loaded(listOf(article)))
            store.remove(1)
            store.remove(99)
            assertEquals(listOf("2"), folder.list()!!.toList())
            // A refresh that was still running must not bring it back.
            assertNull(refresh(1, a to FeedResult.Loaded(listOf(article))))
            assertEquals(listOf("2"), folder.list()!!.toList())
            assertEquals("Second", store.settings(2).title)
            // A new widget with the same number starts fresh.
            assertEquals(WidgetSettings(), store.settings(1))
            assertEquals(emptyList<Article>(), store.content(1).articles)
        }

    @Test
    fun nothingComesBackAfterARemoval() =
        runBlocking {
            val widgets = mutableSetOf(1, 2)
            close()
            store = WidgetStore(folder) { it in widgets }
            store.updateSettings(1) { it.copy(feeds = listOf(a)) }
            store.settings(2)
            widgets -= 1
            store.remove(1)
            assertEquals(emptyList<String>(), store.settings(1).feedsToLoad)
            val content = store.content(1)
            assertEquals(emptyList<Article>(), content.articles)
            assertEquals(0, content.feedCount)
            store.updateSettings(1) { it.copy(title = "Late") }
            assertNull(refresh(1, a to FeedResult.Loaded(listOf(article))))
            val loaded = mutableListOf<String>()
            val late =
                WidgetRefresher(store, load = { urls, _ ->
                    loaded += urls
                    emptyMap()
                })
            assertNull(late.refresh(1, "-"))
            assertEquals(emptyList<String>(), loaded)
            assertEquals(listOf("2"), folder.list()!!.toList())
        }

    @Test
    fun anEndlessTitleIsCutButHiddenWordsSeeAllOfIt() =
        runBlocking {
            val long = "a".repeat(5_000)
            val articles =
                listOf(
                    article.copy(title = "$long Secret"),
                    article.copy(title = long, source = long, link = "https://example.org/2"),
                    article.copy(link = "https://example.org/3"),
                )
            store.updateSettings(1) { it.copy(feeds = listOf(a), hiddenPatterns = listOf("secret")) }
            val shown = refresh(1, a to FeedResult.Loaded(articles))!!.articles
            assertEquals(listOf("https://example.org/2", "https://example.org/3"), shown.map { it.link })
            assertEquals("a".repeat(999) + "…", shown[0].title)
            assertEquals(1_000, shown[0].source.length)
            assertEquals(articles[2], shown[1])
            assertTrue(File(folder, "1/articles.json").length() < 5_000)
            store.updateSettings(1) { it.copy(hiddenPatterns = emptyList()) }
            assertEquals(3, refresh(1, a to FeedResult.Loaded(articles))!!.articles.size)
        }

    @Test
    fun foldersWithoutAWidgetAreDeleted() =
        runBlocking {
            for (id in 1..4) store.settings(id)
            reopen()
            store.settings(1)
            File(folder, "other").mkdir()
            store.removeAllExcept(setOf(2, 4, 5))
            assertEquals(setOf("2", "4", "other"), folder.list()!!.toSet())
        }

    @Test
    fun aBrokenFileGivesDefaultsAndIsKept() =
        runBlocking {
            val broken =
                listOf(
                    "",
                    "{",
                    "[]",
                    "{}",
                    "\u0000\u0000",
                    """{"formatVersion":1,"title":"x"}""",
                    """{"formatVersion":2,"title":"","refreshMinutes":15,"feeds":[],"hiddenPatterns":[]}""",
                )
            for ((i, text) in broken.withIndex()) {
                val file = File(folder, "$i/settings.json")
                file.parentFile!!.mkdirs()
                file.writeText(text)
                assertEquals(text, WidgetSettings(), store.settings(i))
                assertEquals(text, File(folder, "$i/settings.json.bad").readText())
                // The new file is a good one.
                store.updateSettings(i) { it.copy(title = "New") }
                assertFalse(text, File(folder, "$i/settings.json.bad").exists())
                reopen()
                assertEquals("New", store.settings(i).title)
            }
        }

    @Test
    fun brokenArticlesLeaveTheSettingsAlone() =
        runBlocking {
            store.updateSettings(1) { it.copy(title = "Mine", feeds = listOf(a)) }
            refresh(1, a to FeedResult.Loaded(listOf(article)))
            reopen()
            File(folder, "1/articles.json").writeText("{\"formatVersion\":1,")
            val content = store.content(1)
            assertEquals("Mine", content.title)
            assertEquals(emptyList<Article>(), content.articles)
            assertFalse(File(folder, "1/articles.json.bad").exists())
            assertEquals(listOf(article), refresh(1, a to FeedResult.Loaded(listOf(article)))!!.articles)
        }

    @Test
    fun fieldsOfALaterVersionDoNotBreakAFile() =
        runBlocking {
            File(folder, "1").mkdirs()
            File(folder, "1/settings.json").writeText(
                """{"formatVersion":1,"title":"T","refreshMinutes":1,"feeds":["$a"],"hiddenPatterns":[],"new":1}""",
            )
            assertEquals(WidgetSettings("T", 15, listOf(a)), store.settings(1))
        }

    @Test
    fun manyAtOnceDoNotGetInEachOthersWay() =
        runBlocking {
            val jobs =
                (1..200).map { i ->
                    launch(Dispatchers.Default) {
                        when (i % 4) {
                            0 -> store.remove(i % 3)
                            1 -> assertNotNull(store.content(i % 3))
                            else -> store.updateSettings(i % 3) { it.copy(title = "$i") }
                        }
                    }
                }
            jobs.forEach { it.join() }
            store.updateSettings(1) { it.copy(title = "last") }
            assertEquals("last", store.settings(1).title)
        }
}
