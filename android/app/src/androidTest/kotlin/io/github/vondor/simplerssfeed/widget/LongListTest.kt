// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.Activity
import android.app.Instrumentation
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.widget.TestHomeScreen.HostView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Shows lists of growing length in a real widget, reads them to the last article and opens that one. */
@RunWith(Parameterized::class)
class LongListTest(
    private val count: Int,
) {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val browser = FakeBrowser()
    private lateinit var home: TestHomeScreen

    @Before
    fun start() {
        browser.install()
        WidgetArticles.source = TestArticles.source(1)
        home = TestHomeScreen()
    }

    @After
    fun stop() {
        home.close()
        browser.remove()
        WidgetArticles.source = WidgetArticles.stored
    }

    @Test
    fun everyArticleCanBeReachedAndTheLastOneOpens() {
        val widget = home.addWidget()
        home.waitFor("the first article", widget) { widget.shownRows().size == 1 }

        val articles = TestArticles.list(count)
        WidgetArticles.source = TestArticles.source(count)
        val pages = WidgetList.load(context, widget.appWidgetId).pages
        val start = SystemClock.elapsedRealtime()
        WidgetUpdater.update(context, widget.appWidgetId)
        waitForPage(widget, articles[0].title, pages[0].count())
        val milliseconds = SystemClock.elapsedRealtime() - start
        TestHomeScreen.report(
            "Android ${Build.VERSION.RELEASE}: $count articles, new list shown after $milliseconds ms, " +
                "${pages.size} page(s), ${pages[0].count()} articles on the first",
        )
        if (count >= PICTURE_FROM) home.screenshot("widget-$count-articles")

        pages.forEachIndexed { number, page ->
            if (number > 0) {
                home.tap(home.onMain { widget.findViewById(R.id.widget_older) })
                waitForPage(widget, articles[page.first].title, page.count())
            }
            var thereSince: Long? = null
            home.waitFor("article ${page.last + 1} at the end of page ${number + 1}", widget) {
                val atTheEnd = lastTitle(widget) == articles[page.last].title
                // Rows grow when their text arrives, also a moment later, and push the
                // last one out again: go there again until it stays.
                if (atTheEnd) {
                    thereSince = thereSince ?: SystemClock.uptimeMillis()
                } else {
                    thereSince = null
                    widget.list!!.setSelection(page.count() - 1)
                }
                thereSince?.let { SystemClock.uptimeMillis() - it >= STAYS_MS } == true
            }
        }

        val lastRow = home.onMain { widget.shownRows().last() }
        home.tap(lastRow)
        home.waitFor("call of the browser after a tap on the last article", widget) { browser.opened.isNotEmpty() }
        assertEquals(listOf(articles.last().link), browser.opened)

        if (home.onMain { widget.failure != null }) home.fail("Android showed its error view", widget)
        if (home.transactionProblems().isNotEmpty()) home.fail("Android could not send everything", widget)
        if (count == TIMED) {
            assertTrue("$count articles took $milliseconds ms, allowed are $MAX_MS", milliseconds < MAX_MS)
        }
    }

    private fun waitForPage(
        widget: HostView,
        firstTitle: String,
        size: Int,
    ) = home.waitFor("page of $size articles that starts with \"$firstTitle\"", widget) {
        widget.rows == size && widget.list?.firstVisiblePosition == 0 && title(widget, first = true) == firstTitle
    }

    /** The title of the very last row, once that row is on the screen as a whole. */
    private fun lastTitle(widget: HostView): String? {
        val list = widget.list ?: return null
        val last = list.getChildAt(list.childCount - 1) ?: return null
        val shown = list.lastVisiblePosition == widget.rows - 1 && last.bottom <= list.height
        return title(widget, first = false).takeIf { shown }
    }

    private fun title(
        widget: HostView,
        first: Boolean,
    ): String? {
        val row = widget.shownRows().let { if (first) it.firstOrNull() else it.lastOrNull() }
        return row?.findViewById<TextView>(R.id.article_title)?.text?.toString()
    }

    companion object {
        private const val PICTURE_FROM = 500
        private const val TIMED = 500
        private const val STAYS_MS = 1_000L
        private const val MAX_MS = 3_000L

        @JvmStatic
        @Parameterized.Parameters(name = "{0} articles")
        fun counts() = listOf(10, 100, 500, 1_000, 2_000)
    }
}

/** Catches what the app wants to open, so the tests need no browser and no network. */
internal class FakeBrowser : Instrumentation.ActivityMonitor() {
    private val links = mutableListOf<String>()
    val opened: List<String> get() = synchronized(links) { links.toList() }

    override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
        if (intent.action != Intent.ACTION_VIEW) return null
        synchronized(links) { links += intent.dataString.orEmpty() }
        return Instrumentation.ActivityResult(Activity.RESULT_OK, null)
    }

    fun install() = InstrumentationRegistry.getInstrumentation().addMonitor(this)

    fun remove() = InstrumentationRegistry.getInstrumentation().removeMonitor(this)
}
