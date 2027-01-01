// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import androidx.datastore.core.CorruptionException
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.net.TestServer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.PrintStream

/**
 * Feed addresses can hold passwords, so neither an exception nor a log may
 * carry one. What Android itself writes is checked by RefreshTest on a phone.
 */
class NothingLeaksTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val secret = "geheim-4711"

    @Test
    fun anUnreadableFileIsNotQuoted() {
        val feeds = """"feeds":["https://example.org/$secret"]"""
        listOf(
            "$secret",
            "{$secret",
            """{"formatVersion":1,"title":"t","refreshMinutes":15,$feeds,"hiddenPatterns":["$secret""",
            """{"formatVersion":1,"title":"t","refreshMinutes":"$secret",$feeds,"hiddenPatterns":[]}""",
            """{"formatVersion":1,"title":"t",$feeds}""",
            """{"formatVersion":9,"title":"$secret","refreshMinutes":15,$feeds,"hiddenPatterns":[]}""",
        ).forEach { text ->
            val error =
                assertThrows(CorruptionException::class.java) {
                    runBlocking { StoredSerializer(StoredSettings.serializer()).readFrom(text.byteInputStream()) }
                }
            // The whole trace, so causes and suppressed exceptions count too.
            assertFalse(error.stackTraceToString(), secret in error.stackTraceToString())
        }
    }

    @Test
    fun aStorageErrorNamesNoFeed() {
        val folder = File(temporary.root, "widgets")
        val store = WidgetStore(folder)
        runBlocking { store.updateSettings(1) { it.copy(feeds = listOf("https://example.org/$secret")) } }
        // A folder in the place of the file fails on every system, also for root.
        File(folder, "1/articles.json/x").mkdirs()
        File(folder, "1/articles.json.tmp/x").mkdirs()
        val error =
            assertThrows(IOException::class.java) {
                runBlocking {
                    val urls = listOf("https://example.org/$secret")
                    store.storeRefresh(1, urls, urls.associateWith { FeedResult.Loaded(emptyList()) }, 1)
                }
            }
        assertFalse(error.stackTraceToString(), secret in error.stackTraceToString())
        runBlocking { store.close() }
    }

    @Test
    fun failingFeedsAndBrokenFilesPrintNothing() {
        val printed = ByteArrayOutputStream()
        val before = System.out to System.err
        val server = TestServer()
        val folder = File(temporary.root, "widgets")
        val store = WidgetStore(folder)
        try {
            PrintStream(printed, true).let {
                System.setOut(it)
                System.setErr(it)
            }
            runBlocking {
                File(folder, "1").mkdirs()
                File(folder, "1/settings.json").writeText("{\"feeds\":[\"$secret")
                store.settings(1)
                val feeds =
                    listOf(
                        server.page("/$secret/500", "", status = "500 Broken"),
                        server.page("/$secret/page", "<html>$secret</html>"),
                        server.redirect("/$secret/away", "ftp://example.org/$secret"),
                        server.page("/$secret/odd") { it.write("$secret\r\n\r\n".toByteArray()) },
                        "http://127.0.0.1:1/$secret",
                        "http://[$secret/",
                        "http://127.0.0.1:99999/$secret",
                        secret,
                    )
                store.updateSettings(1) { it.copy(feeds = feeds) }
                val content = WidgetRefresher(store).refresh(1, "-")!!
                assertEquals(feeds.size, content.failed.size)
                assertTrue(content.failed.none { secret in it.error.toString() })
                assertTrue(content.failed.any { it.error is LoadFailure.HttpStatus })
            }
        } finally {
            System.setOut(before.first)
            System.setErr(before.second)
            runBlocking { store.close() }
            server.close()
        }
        assertEquals("", printed.toString())
    }
}
