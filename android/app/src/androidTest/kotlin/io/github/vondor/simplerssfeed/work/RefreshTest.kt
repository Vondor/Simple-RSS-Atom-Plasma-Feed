// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.work

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.TestServer
import io.github.vondor.simplerssfeed.data.WidgetStore
import io.github.vondor.simplerssfeed.log.RefreshLog
import io.github.vondor.simplerssfeed.widget.TestHomeScreen
import io.github.vondor.simplerssfeed.widget.TestHomeScreen.HostView
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.TimeUnit

/** Real widgets, real WorkManager and a server on the phone itself. */
@RunWith(AndroidJUnit4::class)
class RefreshTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val server = TestServer()
    private val home = TestHomeScreen()
    private val store = WidgetStore.of(context)
    private val scheduler = RefreshScheduler(context)

    @After
    fun stop() {
        home.close()
        server.close()
    }

    /** Needs no network: without one, the failure is what the refresh leaves. */
    @Test
    fun aNewWidgetLoadsByItselfAndThenEvery15Minutes() {
        val widget = home.addWidget(settings = null)
        home.waitFor("first refresh", widget, LONG) {
            val content = content(widget)
            content.lastUpdated != null || content.failed.isNotEmpty()
        }
        assertEquals(TimeUnit.MINUTES.toMillis(15), interval(widget))
        // Without it, Android cuts the refresh off from the network while the app sleeps.
        assertEquals(NetworkType.CONNECTED, plan(widget).constraints.requiredNetworkType)
    }

    @Test
    fun aPlanOfAnOlderVersionLearnsToAskForANetworkAndKeepsItsTime() {
        val widget = home.addWidget()
        val id = widget.appWidgetId
        val old =
            PeriodicWorkRequestBuilder<RefreshWorker>(45, TimeUnit.MINUTES)
                .setInitialDelay(45, TimeUnit.MINUTES)
                .setInputData(workDataOf(RefreshWorker.WIDGET_ID to id))
                .build()
        WorkManager
            .getInstance(context)
            .enqueueUniquePeriodicWork(
                RefreshScheduler.repeatName(id),
                ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE,
                old,
            ).await()
        val before = plan(widget)
        assertEquals(NetworkType.NOT_REQUIRED, before.constraints.requiredNetworkType)

        scheduler.keepRepeating(id, 45).await()
        val after = plan(widget)
        assertEquals(NetworkType.CONNECTED, after.constraints.requiredNetworkType)
        assertEquals(before.id, after.id)
        assertEquals(before.nextScheduleTimeMillis, after.nextScheduleTimeMillis)
    }

    @Test
    fun aRefreshIsNotedInTheLogWithoutAnAddress() {
        val secret = "geheim-4711"
        val log = RefreshLog.of(context)
        log.clear()
        val feeds = listOf(server.page("/$secret", TestServer.feed("News", "One")), "https://$secret.invalid/")
        val widget = home.addWidget(WidgetSettings(feeds = feeds))
        home.tap(home.onMain { widget.findViewById(R.id.widget_refresh) })
        val mine = "widget ${widget.appWidgetId}, button in the widget"
        home.waitFor("the entry", widget, LONG) { log.entries().any { mine in it && it.endsWith("done") } }
        val entry = log.entries().first { mine in it }
        listOf("screen on", "doze ", "network ", "background data ", "feed 1: 1 articles", "feed 2: no connection (")
            .forEach { assertTrue("$it is missing in: $entry", it in entry) }
        assertFalse(entry, secret in entry)
    }

    @Test
    fun theButtonLoadsAndAFailureKeepsArticlesAndTime() {
        val feed = server.page("/feed", TestServer.feed("News", "One"))
        val widget = home.addWidget(WidgetSettings(feeds = listOf(feed)))
        home.tap(home.onMain { widget.findViewById(R.id.widget_refresh) })
        home.waitFor("the article", widget, LONG) { titles(widget) == listOf("One") }
        val before = content(widget)
        assertNotNull(before.lastUpdated)

        server.page("/feed", "", status = "500 Broken")
        home.tap(home.onMain { widget.findViewById(R.id.widget_refresh) })
        home.waitFor("failure", widget, LONG) { content(widget).failed.size == 1 }
        assertEquals(before.articles, content(widget).articles)
        assertEquals(before.lastUpdated, content(widget).lastUpdated)
        // The home screen may just be building the rows anew after the refresh.
        home.waitFor("the article from before", widget) { titles(widget) == listOf("One") }
    }

    @Test
    fun theWidgetShowsThatARefreshRunsUntilItEnds() {
        val widget = home.addWidget(WidgetSettings(feeds = listOf(server.silent("/slow"))))
        home.tap(home.onMain { widget.findViewById(R.id.widget_refresh) })
        home.waitFor("sign of the refresh", widget, LONG) { isRefreshing(widget) }
        // After its 15 seconds the feed has failed.
        home.waitFor("failure", widget, LONG) { !isRefreshing(widget) && widget.text(R.id.widget_failed_line) != null }

        // One that is cancelled takes its sign away, too.
        home.tap(home.onMain { widget.findViewById(R.id.widget_refresh) })
        home.waitFor("sign of the second refresh", widget, LONG) { isRefreshing(widget) }
        WorkManager.getInstance(context).cancelUniqueWork(RefreshScheduler.nowName(widget.appWidgetId))
        home.waitFor("end of the sign", widget, 10_000) { !isRefreshing(widget) }
    }

    private fun isRefreshing(widget: HostView): Boolean {
        val (button, sign) =
            listOf(
                R.id.widget_refresh,
                R.id.widget_refreshing,
            ).map { widget.findViewById<View>(it).isShown }
        assertTrue(button != sign)
        return sign
    }

    @Test
    fun changedSettingsAreShownLoadedAndPlanned() {
        val widget = home.addWidget()
        val feed = server.page("/feed", TestServer.feed("News", "One", "Two"))
        runBlocking {
            store.updateSettings(widget.appWidgetId) {
                WidgetSettings("Mine", refreshMinutes = 60, feeds = listOf(feed), hiddenPatterns = listOf("two"))
            }
        }
        scheduler.settingsChanged(widget.appWidgetId)
        home.waitFor("title and article", widget, LONG) {
            widget.text(R.id.widget_title) == "Mine" && titles(widget) == listOf("One")
        }
        assertEquals(TimeUnit.MINUTES.toMillis(60), interval(widget))
    }

    @Test
    fun theSearchFieldGoesAndComesWithItsSetting() {
        val widget = home.addWidget()
        listOf(false, true).forEach { on ->
            runBlocking { store.updateSettings(widget.appWidgetId) { it.copy(showSearch = on) } }
            scheduler.settingsChanged(widget.appWidgetId)
            home.waitFor("search field: $on", widget, LONG) { (widget.text(R.id.widget_search) != null) == on }
        }
    }

    @Test
    fun aNewerRefreshReplacesARunningOneAndOtherWidgetsGoOn() {
        val slow = server.silent("/slow")
        val good = server.page("/good", TestServer.feed("News", "One"))
        val first = home.addWidget(WidgetSettings(feeds = listOf(slow)), heightDp = 300, gravity = Gravity.TOP)
        val second = home.addWidget(WidgetSettings(feeds = listOf(good)), heightDp = 300, gravity = Gravity.BOTTOM)

        scheduler.refreshNow(first.appWidgetId)
        home.waitFor("request for the slow feed", first, LONG) { server.requests.isNotEmpty() }
        scheduler.refreshNow(second.appWidgetId)
        home.waitFor("article of the other widget", second, LONG) { titles(second) == listOf("One") }

        // The connection of the replaced refresh ends long before its 15 seconds are over.
        val replaced = work(RefreshScheduler.nowName(first.appWidgetId)).single().id
        scheduler.refreshNow(first.appWidgetId)
        home.waitFor("second request for the slow feed", first, LONG) {
            server.requests.count { "/slow" in it.first() } == 2
        }
        val now = work(RefreshScheduler.nowName(first.appWidgetId)).single()
        assertFalse(now.id == replaced)
        assertEquals(WorkInfo.State.RUNNING, now.state)
        assertTrue(content(first).failed.isEmpty())
    }

    @Test
    fun aRemovedWidgetIsForgotten() {
        val widget = home.addWidget(WidgetSettings(feeds = listOf(server.silent("/slow"))))
        val id = widget.appWidgetId
        scheduler.refreshNow(id)
        home.waitFor("request for the feed", widget, LONG) { server.requests.isNotEmpty() }
        home.removeWidget(widget)
        val folder = File(context.noBackupFilesDir, "widgets/$id")
        home.waitFor("removal", widget, LONG) {
            !folder.exists() &&
                (work(RefreshScheduler.nowName(id)) + work(RefreshScheduler.repeatName(id)))
                    .all { it.state == WorkInfo.State.CANCELLED }
        }
        assertTrue(server.hungUp("/slow", 5_000))
        // Too late: the widget is gone.
        scheduler.refreshNow(id)
        home.waitFor("end of the late refresh", widget, LONG) {
            work(RefreshScheduler.nowName(id)).all { it.state.isFinished }
        }
        assertFalse(folder.exists())
        assertEquals(1, server.requests.size)
    }

    @Test
    fun noFeedAddressIsInAndroidsLog() {
        val secret = "geheim-4711"
        val feeds =
            listOf(
                server.page("/$secret/good", TestServer.feed("News", "One")),
                server.page("/$secret/broken", "", status = "500 Broken"),
                server.redirect("/$secret/moved", server.url("/$secret/good")),
                "http://127.0.0.1:1/$secret",
                "https://$secret.invalid/",
                "http://[$secret/",
            )
        val widget = home.addWidget(WidgetSettings(feeds = feeds))
        scheduler.settingsChanged(widget.appWidgetId)
        home.waitFor("four failed feeds", widget, LONG) {
            content(widget).failed.size == 4 && titles(widget) == listOf("One")
        }
        assertEquals(emptyList<String>(), home.log().filter { secret in it })
    }

    private fun content(widget: HostView) = runBlocking { store.content(widget.appWidgetId) }

    private fun titles(widget: HostView) =
        widget.shownRows().map { it.findViewById<TextView>(R.id.article_title).text.toString() }

    private fun work(name: String): List<WorkInfo> =
        WorkManager.getInstance(context).getWorkInfosForUniqueWork(name).get()

    /** Of the repeating refresh, which has to be planned. */
    private fun interval(widget: HostView): Long? {
        val planned = plan(widget)
        assertEquals(WorkInfo.State.ENQUEUED, planned.state)
        return planned.periodicityInfo?.repeatIntervalMillis
    }

    private fun plan(widget: HostView): WorkInfo = work(RefreshScheduler.repeatName(widget.appWidgetId)).single()

    private companion object {
        /** A slow emulator needs a while, and a dead feed 15 seconds. */
        const val LONG = 60_000L
    }
}
