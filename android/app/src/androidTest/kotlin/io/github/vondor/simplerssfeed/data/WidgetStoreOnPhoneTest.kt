// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import android.content.Context
import android.content.pm.ApplicationInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.TestServer
import io.github.vondor.simplerssfeed.widget.TestHomeScreen
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The storage with Android's own files and JSON code, and where it is on the phone. */
@RunWith(AndroidJUnit4::class)
class WidgetStoreOnPhoneTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val folder = File(context.noBackupFilesDir, "test-widgets")
    private var store = WidgetStore(folder)
    private val server = TestServer()

    @After
    fun clean() {
        server.close()
        runBlocking { store.close() }
        folder.deleteRecursively()
    }

    @Test
    fun twoWidgetsKeepTheirSettingsAndArticles() =
        runBlocking {
            val feed = server.page("/feed", TestServer.feed("News", "Grüße"))
            store.updateSettings(1) { it.copy(title = "First", feeds = listOf(feed)) }
            store.updateSettings(2) { it.copy(title = "Second", refreshMinutes = 60) }
            WidgetRefresher(store).refresh(1, "-")
            store.close()
            store = WidgetStore(folder)
            assertEquals("First", store.settings(1).title)
            assertEquals(listOf("Grüße"), store.content(1).articles.map { it.title })
            assertEquals(WidgetSettings("Second", 60), store.settings(2))
        }

    @Test
    fun aRemovedWidgetLeavesNothing() =
        runBlocking {
            store.settings(1)
            store.settings(2)
            store.settings(3)
            store.remove(1)
            store.removeAllExcept(setOf(2))
            assertEquals(listOf("2"), folder.list()!!.toList())
        }

    @Test
    fun aBrokenFileGivesDefaultsAndIsKept() =
        runBlocking {
            File(folder, "1").mkdirs()
            File(folder, "1/settings.json").writeText("{broken")
            assertEquals(WidgetSettings(), store.settings(1))
            assertEquals("{broken", File(folder, "1/settings.json.bad").readText())
        }

    @Test
    fun theAppsStoreIsOutsideEveryBackup() =
        runBlocking {
            val own = WidgetStore.of(context)
            assertTrue(own === WidgetStore.of(context))
            val id =
                TestHomeScreen().use { home ->
                    val id = home.addWidget().appWidgetId
                    own.settings(id)
                    assertTrue(File(context.noBackupFilesDir, "widgets/$id/settings.json").isFile)
                    id
                }
            // The home screen has removed the widget; whoever still asks for it does not bring it back.
            own.remove(id)
            assertEquals(emptyList<String>(), own.settings(id).feeds)
            assertFalse(File(context.noBackupFilesDir, "widgets/$id").exists())
            assertEquals(0, context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        }
}
