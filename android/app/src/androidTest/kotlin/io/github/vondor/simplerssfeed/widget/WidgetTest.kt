// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.widget.RemoteViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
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
        WidgetArticles.source = buildTypeArticles
    }

    private fun homeScreen() = TestHomeScreen().also { home = it }

    @Test
    fun saysSoWhenThereAreNoArticles() {
        WidgetArticles.source = ArticleSource { _, _ -> WidgetContent("", emptyList()) }
        val home = homeScreen()
        val widget = home.addWidget()
        home.waitFor("note that there are no articles", widget) {
            widget.text(R.id.widget_empty) == context.getString(R.string.widget_no_articles) &&
                widget.text(R.id.widget_title) == null &&
                widget.rows == 0
        }
    }

    @Test
    fun aTapOpensWebPagesOnly() {
        val articles = TestArticles.list(2)
        val unsafe = articles[0].copy(link = "javascript:alert(1)")
        WidgetArticles.source = ArticleSource { _, _ -> WidgetContent("", listOf(unsafe, articles[1])) }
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
