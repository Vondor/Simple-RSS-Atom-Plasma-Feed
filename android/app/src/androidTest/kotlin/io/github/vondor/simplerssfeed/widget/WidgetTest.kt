// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.widget.RemoteViews
import android.widget.TextView
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

@RunWith(AndroidJUnit4::class)
class WidgetTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val browser = FakeBrowser()
    private var home: TestHomeScreen? = null

    @Before
    fun start() = browser.install()

    @After
    fun stop() {
        home?.close()
        browser.remove()
        WidgetArticles.source = WidgetArticles.stored
    }

    private fun homeScreen() = TestHomeScreen().also { home = it }

    @Test
    fun saysSoWhenThereAreNoArticles() {
        WidgetArticles.source = TestArticles.source("", emptyList())
        val home = homeScreen()
        val widget = home.addWidget()
        home.waitFor("note that there are no articles", widget) {
            widget.text(R.id.widget_empty) == context.getString(R.string.app_no_articles) &&
                widget.text(R.id.widget_title) == null &&
                widget.rows == 0
        }
    }

    @Test
    fun aTapOpensWebPagesOnly() {
        val articles = TestArticles.list(2)
        val unsafe = articles[0].copy(link = "javascript:alert(1)")
        WidgetArticles.source = TestArticles.source("", listOf(unsafe, articles[1]))
        val home = homeScreen()
        val widget = home.addWidget()
        home.waitFor("two articles", widget) { widget.shownRows().size == 2 }
        home.tap(home.onMain { widget.shownRows()[0] })
        SystemClock.sleep(1_000)
        home.tap(home.onMain { widget.shownRows()[1] })
        home.waitFor("call of the browser", widget) { browser.opened.isNotEmpty() }
        assertEquals(listOf(articles[1].link), browser.opened)
    }

    @Test
    fun aRowUsedAgainForgetsTheLinkBefore() {
        val articles =
            TestArticles.list(60).mapIndexed { number, article ->
                if (number < 15) article else article.copy(link = "javascript:alert($number)")
            }
        WidgetArticles.source = TestArticles.source("", articles)
        val home = homeScreen()
        val widget = home.addWidget()
        home.waitFor("all articles", widget) { widget.rows == 60 && widget.shownRows().size > 3 }
        repeat(4) { tap ->
            TestHomeScreen.report(
                "before tap $tap the list begins at row ${home.onMain { widget.list!!.firstVisiblePosition }}",
            )
            // In small steps like a finger, so that Android uses the rows again. Anew for each
            // tap: the home screen may build the list again, which then starts at its top.
            home.waitFor("articles without a link", widget) {
                val there = widget.list!!.firstVisiblePosition >= 20
                if (!there) widget.list!!.scrollListBy(400)
                there && widget.shownRows().size > 3
            }
            // The first and the last row may be cut off.
            val row = home.onMain { widget.shownRows().let { it[1 + tap % (it.size - 2)] } }
            val title = home.onMain { row.findViewById<TextView>(R.id.article_title).text.toString() }
            home.tap(row)
            SystemClock.sleep(1_000)
            assertEquals("opened by \"$title\"", emptyList<String>(), browser.opened)
        }
    }

    @Test
    fun aLinkWithASpaceOrBackslashOpensEncoded() {
        val article = TestArticles.list(1)[0].copy(link = "https://news.example.org/a b\\c")
        WidgetArticles.source = TestArticles.source("", listOf(article))
        val home = homeScreen()
        val widget = home.addWidget()
        home.waitFor("the article", widget) { widget.shownRows().size == 1 }
        home.tap(home.onMain { widget.shownRows()[0] })
        home.waitFor("call of the browser", widget) { browser.opened.isNotEmpty() }
        assertEquals(listOf("https://news.example.org/a%20b%5Cc"), browser.opened)
    }

    /** Calls the activity past the list, which already leaves out such links. */
    @Test
    fun theLastStepBeforeTheBrowserChecksTheLinkItself() {
        val links = listOf("javascript:alert(1)", "file:///sdcard/a", "intent://example.org#Intent;end", null)
        (links + "https://example.org/a b").forEach { link ->
            context.startActivity(
                Intent(context, OpenArticleActivity::class.java)
                    .setData(link?.toUri())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
        val end = SystemClock.uptimeMillis() + 30_000
        while (browser.opened.isEmpty() && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        SystemClock.sleep(1_000)
        assertEquals(listOf("https://example.org/a%20b"), browser.opened)
    }

    /** Otherwise Android starts the activity anew, and it opens the article a second time. */
    @Test
    fun aChangeOfThePhoneDoesNotOpenAnArticleTwice() {
        val activity = ComponentName(context, OpenArticleActivity::class.java)
        val kept = context.packageManager.getActivityInfo(activity, 0).configChanges
        listOf(
            ActivityInfo.CONFIG_ORIENTATION,
            ActivityInfo.CONFIG_SCREEN_SIZE,
            ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE,
            ActivityInfo.CONFIG_SCREEN_LAYOUT,
            ActivityInfo.CONFIG_DENSITY,
            ActivityInfo.CONFIG_UI_MODE,
            ActivityInfo.CONFIG_LOCALE,
            ActivityInfo.CONFIG_LAYOUT_DIRECTION,
            ActivityInfo.CONFIG_FONT_SCALE,
        ).forEach { change -> assertEquals("change $change", change, kept and change) }
    }

    /** Each widget has its own list: loading one must not count for the other. */
    @Test
    fun aSecondWidgetNeverKeepsOldArticles() {
        WidgetArticles.source = TestArticles.source(1)
        val home = homeScreen()
        val widgets = listOf(Gravity.TOP, Gravity.BOTTOM).map { home.addWidget(heightDp = 300, gravity = it) }
        widgets.forEach { widget -> home.waitFor("the first article", widget) { widget.shownRows().size == 1 } }

        // As many loads of the first widget as possible while the second one is updated.
        val stop = AtomicBoolean()
        val other = ArticleListService.intent(context, widgets[0].appWidgetId, 0)
        val busy = thread { while (!stop.get()) ArticleListService().rowsOf(context, other).onDataSetChanged() }
        try {
            repeat(5) { round ->
                val count = round + 2
                WidgetArticles.source = TestArticles.source(count)
                WidgetUpdater.update(context, widgets[1].appWidgetId)
                home.waitFor("list of $count articles", widgets[1]) { widgets[1].rows == count }
            }
        } finally {
            stop.set(true)
            busy.join()
        }
    }

    /** Android 16 has once brought the state from before back a moment after the new one. */
    @Test
    fun anUpdateStays() {
        WidgetArticles.source = TestArticles.source("Before", TestArticles.list(1))
        val home = homeScreen()
        val widget = home.addWidget()
        home.waitFor("the first article", widget) { widget.shownRows().size == 1 }
        listOf("First" to 2, "Second" to 3).forEach { (title, count) ->
            WidgetArticles.source = TestArticles.source(title, TestArticles.list(count))
            WidgetUpdater.update(context, widget.appWidgetId)
            val isNew = { widget.text(R.id.widget_title) == title && widget.rows == count }
            home.waitFor("$title, $count articles", widget) { isNew() }
            val end = SystemClock.uptimeMillis() + 5_000
            while (SystemClock.uptimeMillis() < end) {
                if (!home.onMain { isNew() }) home.fail("$title went away again", widget)
                SystemClock.sleep(50)
            }
        }
    }

    @Test
    fun twoLongWidgetsUpdateAtTheSameTime() {
        WidgetArticles.source = TestArticles.source(1)
        val home = homeScreen()
        val widgets = listOf(Gravity.TOP, Gravity.BOTTOM).map { home.addWidget(heightDp = 300, gravity = it) }
        widgets.forEach { widget -> home.waitFor("the first article", widget) { widget.shownRows().size == 1 } }

        WidgetArticles.source = TestArticles.source(2_000)
        val size = WidgetList.load(context, widgets[0].appWidgetId).pages[0].count()
        widgets.map { thread { WidgetUpdater.update(context, it.appWidgetId) } }.forEach { it.join() }
        widgets.forEach { widget -> home.waitFor("page of $size articles", widget) { widget.rows == size } }
        if (home.transactionProblems().isNotEmpty()) home.fail("Android could not send everything", widgets[0])
    }

    /**
     * Not a check but a measurement, only in the log: how many rows arrive when
     * all are sent at once, as Glance's LazyColumn does from Android 12L on.
     */
    @Test
    fun measuresTheWayWithoutPages() {
        assumeTrue("Android can do this since version 12", Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
        listOf(500, 1_000, 2_000).forEach { count ->
            WidgetArticles.source = TestArticles.source(1)
            val home = homeScreen()
            val widget = home.addWidget()
            home.waitFor("the first article", widget) { widget.shownRows().size == 1 }
            val result = runCatching { sendAllAtOnce(widget.appWidgetId, count) }.exceptionOrNull()
            val end = SystemClock.uptimeMillis() + 5_000
            while (home.onMain { widget.rows } != count && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
            TestHomeScreen.report(
                "Android ${Build.VERSION.RELEASE}: $count articles without pages, ${home.onMain {
                    widget.rows
                }} arrived, " +
                    "error: ${result ?: "none"}, in the log: ${home.transactionProblems().firstOrNull() ?: "nothing"}",
            )
            home.close()
            this.home = null
        }
    }

    private fun sendAllAtOnce(
        appWidgetId: Int,
        count: Int,
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val items = RemoteViews.RemoteCollectionItems.Builder()
        TestArticles.list(count).forEachIndexed { index, article ->
            val row = ArticleRow.of(article, "29.12.2026 04:10")
            items.addItem(index.toLong(), ArticleListService.rowViews(context, row))
        }
        val views = RemoteViews(context.packageName, R.layout.widget)
        views.setRemoteAdapter(R.id.widget_list, items.build())
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, views)
    }
}
