// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.MainActivity
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FailedFeed
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.ui.AppIntents
import io.github.vondor.simplerssfeed.widget.TestHomeScreen.HostView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** What the buttons open, other sizes, and what Android gets for its list of widgets. */
@RunWith(AndroidJUnit4::class)
class WidgetButtonsTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private lateinit var home: TestHomeScreen

    @Before
    fun start() {
        WidgetArticles.source = TestArticles.source(20)
        home = TestHomeScreen()
        home.showWallpaper()
    }

    @After
    fun stop() {
        home.close()
        WidgetArticles.source = WidgetArticles.stored
    }

    private fun <T : View> find(
        widget: HostView,
        id: Int,
    ): T = home.onMain { widget.findViewById(id) }

    private fun articles(widget: HostView) =
        home.waitFor("articles", widget) { widget.rows > 0 && widget.shownRows().isNotEmpty() }

    /** Two widgets, because Android could mix up their buttons. */
    @Test
    fun searchFieldAndSettingsButtonOpenThePagesOfTheirWidget() {
        val widgets = List(2) { home.addWidget() }
        // The second one lies above the first.
        widgets.reversed().forEach { widget ->
            articles(widget)
            val id = widget.appWidgetId
            check(AppIntents.list(context, id, search = true), widget, R.id.widget_search)
            check(AppIntents.settings(context, id), widget, R.id.widget_settings)
            home.removeWidget(widget)
        }
    }

    @Test
    fun aTapOnTheSmallWidgetOpensTheList() {
        val widget = home.addWidget(widthDp = 110, heightDp = 120)
        check(AppIntents.list(context, widget.appWidgetId), widget, R.id.widget_small)
    }

    private fun check(
        expected: Intent,
        widget: HostView,
        button: Int,
    ) {
        val opened = home.open(MainActivity::class.java, find(widget, button))
        try {
            assertTrue("${opened.intent}", expected.filterEquals(opened.intent))
            assertEquals(expected.getBooleanExtra("search", false), opened.intent.getBooleanExtra("search", false))
        } finally {
            close(opened, widget)
        }
    }

    private fun close(
        window: Activity,
        widget: HostView,
    ) {
        home.onMain { window.finishAndRemoveTask() }
        home.waitFor("return to the home screen", widget) { widget.hasWindowFocus() }
    }

    @Test
    fun theWindowWithTheReasonsLeadsToTheSettingsAndCloses() {
        val content = TestArticles.source(20).load(context, 0)
        val failed = listOf(FailedFeed<LoadFailure>("https://example.org/feed", LoadFailure.NoAnswer))
        WidgetArticles.source = ArticleSource { _, _ -> content.copy(failed = failed, feedCount = 4) }
        val widget = home.addWidget()
        articles(widget)
        home.open(FailuresActivity::class.java, find(widget, R.id.widget_failed))
        home.waitForText(context.getString(R.string.app_no_answer, "https://example.org/feed"))
        home.click(context.getString(R.string.app_close))
        home.waitFor("return to the home screen", widget) { widget.hasWindowFocus() }

        val window = home.open(FailuresActivity::class.java, find(widget, R.id.widget_failed))
        home.click(context.getString(R.string.app_settings))
        val settings = home.waitForWindow(MainActivity::class.java)
        assertTrue("${settings.intent}", AppIntents.settings(context, widget.appWidgetId).filterEquals(settings.intent))
        assertTrue(window.isFinishing)
        close(settings, widget)
    }

    @Test
    fun aRefreshOnALaterPageLeadsToTheTopOfTheFirst() {
        WidgetArticles.source = TestArticles.source(2_000)
        val widget = home.addWidget()
        articles(widget)
        val pages = WidgetList.load(context, widget.appWidgetId).pages
        assumeTrue("Up to Android 14 there is one page", pages.size > 2)
        listOf(1, 2).forEach { number ->
            WidgetUpdater.update(context, widget.appWidgetId, number)
            home.waitFor("page ${number + 1}", widget) { firstTitle(widget) == title(pages[number]) }
            home.waitFor("the middle of the page", widget) {
                val there = widget.list!!.firstVisiblePosition >= 10
                if (!there) widget.list!!.scrollListBy(400)
                there
            }
            WidgetUpdater.update(context, widget.appWidgetId)
            home.waitFor("the top of the first page", widget) {
                widget.list?.firstVisiblePosition == 0 && firstTitle(widget) == title(pages[0])
            }
        }
    }

    @Test
    fun aNewSizeChangesTheFormAndKeepsThePage() {
        WidgetArticles.source = TestArticles.source(2_000)
        val widget = home.addWidget()
        articles(widget)
        val pages = WidgetList.load(context, widget.appWidgetId).pages
        if (pages.size > 1) {
            home.tap(find(widget, R.id.widget_older))
            home.waitFor("second page", widget) {
                widget.rows == pages[1].count() &&
                    firstTitle(widget) == title(pages[1])
            }
        }
        val page = pages[pages.size.coerceAtMost(2) - 1]

        home.resize(widget, 260, 170)
        home.waitFor("list without a search field", widget) {
            widget.findViewById<View>(R.id.widget_search) == null && widget.rows == page.count()
        }
        home.resize(widget, 110, 120)
        home.waitFor("icon", widget) { widget.findViewById<View>(R.id.widget_small) != null && widget.list == null }
        home.resize(widget, 300, 400)
        home.waitFor("whole widget again", widget) {
            widget.findViewById<View>(R.id.widget_search) != null &&
                widget.rows == page.count() &&
                firstTitle(widget) == title(page)
        }
    }

    @Test
    fun aVeryLowWidgetShowsArticlesInsteadOfThePageButtons() {
        WidgetArticles.source = TestArticles.source(2_000)
        val widget = home.addWidget(widthDp = 180, heightDp = 115)
        articles(widget)
        val density = widget.resources.displayMetrics.density
        home.waitFor("room for an article", widget) {
            !widget.findViewById<View>(R.id.widget_pages).isShown && widget.list!!.height >= 48 * density
        }
        if (WidgetList.load(context, widget.appWidgetId).pages.size == 1) return
        home.resize(widget, 180, 400)
        home.waitFor("page buttons", widget) { widget.findViewById<View>(R.id.widget_pages).isShown }
    }

    /** Home screens tell the sizes of both positions of the phone; then the widget travels in two forms at once. */
    @Test
    fun aLongListWithTwoFormsArrives() {
        val widget = home.addWidget(lying = 640 to 160)
        articles(widget)
        WidgetArticles.source = TestArticles.source(2_000)
        val rows = WidgetList.load(context, widget.appWidgetId).pages[0].count()
        WidgetUpdater.update(context, widget.appWidgetId)
        home.waitFor("$rows articles", widget) { widget.rows == rows && widget.shownRows().isNotEmpty() }
        assertNotNull(find(widget, R.id.widget_search))
        if (home.transactionProblems().isNotEmpty()) home.fail("Android could not send everything", widget)
    }

    private fun title(page: IntRange) = TestArticles.list(2_000)[page.first].title

    private fun firstTitle(widget: HostView): String? =
        widget
            .shownRows()
            .firstOrNull()
            ?.findViewById<TextView>(R.id.article_title)
            ?.text
            ?.toString()

    @Test
    fun fromAndroid15OnTheExampleIsHandedOver() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM)
        // In the check before, because Lint does not know assumeTrue.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        // The app itself has done it by now or does it here.
        WidgetPreview.handOver(context)
        val manager = AppWidgetManager.getInstance(context)
        val widget = ComponentName(context, RssWidget::class.java)
        val category = AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN
        assertEquals(R.layout.widget_preview, manager.getWidgetPreview(widget, null, category)?.layoutId)
    }
}
