// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import io.github.vondor.simplerssfeed.PhoneLooks
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.core.refresh.WidgetState
import io.github.vondor.simplerssfeed.ui.OpenedApp
import io.github.vondor.simplerssfeed.widget.TestHomeScreen.HostView
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Shows every state of the widget in light, in dark and with the largest text, and takes a picture of each. */
@RunWith(Parameterized::class)
class WidgetStatesTest(
    private val look: PhoneLooks,
) {
    private val news = OpenedApp.morningNews()
    private val urls = news.keys.toList()
    private val failure = FeedResult.Failed(LoadFailure.NoAnswer)
    private lateinit var home: TestHomeScreen

    @Before
    fun start() {
        look.set()
        show(news)
        home = TestHomeScreen()
        home.showWallpaper()
    }

    @After
    fun stop() {
        home.close()
        WidgetArticles.source = WidgetArticles.stored
    }

    /** What the widget holds after one refresh for each of [results]. */
    private fun show(
        vararg results: Map<String, FeedResult<LoadFailure>>,
        title: String = "Morning news",
        search: Boolean = true,
        at: Long = System.currentTimeMillis(),
    ) {
        val state = results.fold(WidgetState()) { state, result -> state.after(result.keys.toList(), result, at) }
        val feeds = results.lastOrNull()?.keys.orEmpty()
        val content = WidgetContent.of(WidgetSettings(title, feeds = feeds.toList(), showSearch = search), state)
        WidgetArticles.source = ArticleSource { _, _ -> content }
    }

    private fun picture(name: String) = home.screenshot("widget-$name-$look")

    private fun text(
        id: Int,
        vararg values: Any,
    ) = OpenedApp.targetContext.getString(id, *values)

    private fun view(
        widget: HostView,
        id: Int,
    ): View? = home.onMain { widget.findViewById<View>(id)?.takeIf { it.isShown } }

    @Test
    fun articles() {
        val widget = home.addWidget()
        home.waitFor("articles", widget) { widget.rows == 9 && widget.shownRows().size > 1 }
        assertEquals("Morning news", home.onMain { widget.text(R.id.widget_title) })
        assertEquals(text(R.string.app_search), home.onMain { widget.text(R.id.widget_search) })
        assertEquals(null, view(widget, R.id.widget_failed))
        assertEquals(null, view(widget, R.id.widget_pages))
        home.checkControls(widget)
        home.checkNothingIsCutOff(widget)
        picture("articles")
    }

    /** Large text takes more lines: the list can be scrolled, and the title gets the room there is. */
    @Test
    fun longTextsAreNotCutOffWhenTextIsLarge() {
        assumeTrue(look.isTextLarge)
        val article =
            "The city library opens on Sundays from January, and everybody is welcome to the first day" to
                "29.12.2026 04:10"
        val source = "News from the northern and southern quarters of the city"
        show(mapOf(urls[0] to OpenedApp.loaded(source, article)), title = "Morning news from everywhere in the world")
        val widget = home.addWidget(widthDp = 320, heightDp = 600)
        home.waitFor("the article", widget) { widget.shownRows().isNotEmpty() }
        home.checkNothingIsCutOff(widget)
        home.checkControls(widget)
        picture("long-texts")
    }

    /** Without a title, the search field moves up beside the buttons and leaves no gap. */
    @Test
    fun withoutATitle() {
        show(news, title = " ")
        val widget = home.addWidget()
        home.waitFor("articles", widget) { widget.shownRows().isNotEmpty() }
        assertEquals(null, view(widget, R.id.widget_title))
        val (search, settings) =
            listOf(
                R.id.widget_search,
                R.id.widget_settings,
            ).map { view(widget, it)!!.middle(widget) }
        assertTrue("search field at $search, buttons at $settings", search in settings - 5..settings + 5)
        home.checkControls(widget)
        picture("no-title")
    }

    @Test
    fun withoutTheSearchField() {
        show(news, search = false)
        val widget = home.addWidget()
        home.waitFor("articles", widget) { widget.rows == 9 && widget.shownRows().isNotEmpty() }
        assertEquals(null, view(widget, R.id.widget_search))
        home.checkControls(widget)
        picture("no-search")

        // With a title above it, the time of the update stands in the field's place, else beside the buttons.
        show(news, title = "", search = false)
        WidgetUpdater.update(OpenedApp.targetContext, widget.appWidgetId)
        home.waitFor("widget without a title", widget) { widget.findViewById<View>(R.id.widget_title) == null }
        assertEquals(null, view(widget, R.id.widget_search))
        assertNotEquals(null, view(widget, R.id.widget_updated))
        home.checkControls(widget)
        picture("no-title-no-search")
    }

    @Test
    fun aFailedFeed() {
        show(news, news + (urls.last() to failure))
        val widget = home.addWidget()
        home.waitFor("articles", widget) { widget.rows == 9 && widget.shownRows().isNotEmpty() }
        val line = OpenedApp.targetContext.resources.getQuantityString(R.plurals.app_failed, 1, 1, 4)
        assertEquals(line, home.onMain { widget.text(R.id.widget_failed_line) })
        home.checkControls(widget)
        picture("failed-feed")
    }

    /** The articles are from the day before, so their time has its date. */
    @Test
    fun noConnection() {
        show(news, at = System.currentTimeMillis() - DAY)
        val before = WidgetArticles.source.load(OpenedApp.targetContext, 0)
        val failed = before.copy(failed = WidgetState().after(urls, urls.associateWith { failure }, 0).failed)
        WidgetArticles.source = ArticleSource { _, _ -> failed }
        val widget = home.addWidget()
        home.waitFor("articles", widget) { widget.rows == 9 && widget.shownRows().isNotEmpty() }
        val updated = home.onMain { widget.text(R.id.widget_updated) }.orEmpty()
        assertTrue(updated, updated.startsWith(text(R.string.app_all_failed)))
        assertTrue(updated, updated.length > text(R.string.app_all_failed_showing, "10:10 AM").length)
        home.checkControls(widget)
        home.checkNothingIsCutOff(widget)
        picture("no-connection")
    }

    @Test
    fun noArticles() {
        show(mapOf(urls[0] to FeedResult.Loaded(emptyList())))
        val widget = home.addWidget()
        home.waitFor("the note", widget) { widget.text(R.id.widget_empty) == text(R.string.app_no_articles) }
        picture("no-articles")
    }

    @Test
    fun noFeeds() {
        show()
        val widget = home.addWidget()
        val line = text(R.string.app_last_updated, text(R.string.app_no_sources))
        home.waitFor("the note", widget) { widget.text(R.id.widget_updated) == line }
        assertEquals(text(R.string.app_no_articles), home.onMain { widget.text(R.id.widget_empty) })
        home.checkControls(widget)
        picture("no-feeds")
    }

    @Test
    fun theFirstRefreshAndALaterOne() {
        val new = WidgetContent.of(WidgetSettings(), WidgetState())
        WidgetArticles.source = ArticleSource { _, _ -> new }
        val widget = home.addWidget()
        val id = widget.appWidgetId
        // Its feeds are loaded at once, so it does not complain that there is nothing.
        home.waitFor("the note", widget) { widget.text(R.id.widget_empty) == text(R.string.refreshing) }

        WidgetUpdater.refreshStarted(id, "first")
        WidgetUpdater.update(OpenedApp.targetContext, id)
        home.waitFor("sign of the refresh", widget) {
            widget.text(R.id.widget_empty) == text(R.string.refreshing) &&
                widget.findViewById<View>(R.id.widget_refreshing).isShown
        }
        assertEquals(null, view(widget, R.id.widget_refresh))
        picture("first-refresh")

        show(news)
        WidgetUpdater.update(OpenedApp.targetContext, id)
        home.waitFor("articles", widget) { widget.shownRows().isNotEmpty() }
        assertNotEquals(null, view(widget, R.id.widget_refreshing))
        picture("refreshing")

        assertTrue(WidgetUpdater.refreshEnded(id, "first"))
        WidgetUpdater.update(OpenedApp.targetContext, id)
        home.waitFor("button to refresh", widget) { widget.findViewById<View>(R.id.widget_refresh).isShown }
        assertEquals(null, view(widget, R.id.widget_refreshing))
    }

    @Test
    fun smallSizes() {
        val low = home.addWidget(widthDp = 280, heightDp = 190, gravity = Gravity.TOP or Gravity.START)
        home.waitFor("list without a search field", low) {
            low.shownRows().isNotEmpty() && low.findViewById<View>(R.id.widget_search) == null
        }
        home.checkControls(low)

        val titled = home.addWidget(widthDp = 110, heightDp = 120, gravity = Gravity.CENTER_VERTICAL or Gravity.START)
        home.waitFor("title", titled) { titled.text(R.id.widget_small_title) == "Morning news" }
        home.checkControls(titled)

        show(news, title = "")
        val untitled = home.addWidget(widthDp = 110, heightDp = 120, gravity = Gravity.CENTER)
        home.waitFor("icon", untitled) {
            untitled.findViewById<View>(R.id.widget_small)?.contentDescription == text(R.string.app_name)
        }
        assertEquals(null, view(untitled, R.id.widget_small_title))
        home.checkControls(untitled)

        show(news, news + (urls.last() to failure))
        val lowest = home.addWidget(widthDp = 280, heightDp = 140, gravity = Gravity.BOTTOM or Gravity.START)
        home.waitFor("list below one line", lowest) {
            lowest.shownRows().isNotEmpty() && lowest.findViewById<View>(R.id.widget_title) == null
        }
        assertNotEquals(null, view(lowest, R.id.widget_failed_line))
        assertEquals(null, view(lowest, R.id.widget_updated))
        picture("small")
        home.checkControls(lowest)
    }

    /** Long texts in a narrow widget take many lines; an article still has to fit below them. */
    @Test
    fun everySizeHasRoomForAnArticle() {
        val long = "Morning news from everywhere in the world"
        val sizes = listOf(180 to 130, 180 to 150, 180 to 220, 250 to 255, 180 to 330, 360 to 210)
        listOf(news + (urls.last() to failure), news.mapValues { failure }).forEachIndexed { number, later ->
            show(news, later, title = long)
            val widget = home.addWidget(widthDp = 180, heightDp = 130)
            sizes.forEach { (width, height) ->
                home.resize(widget, width, height)
                home.waitFor("room at $width x $height, state $number", widget) {
                    val list = widget.list
                    val density = widget.resources.displayMetrics.density
                    widget.shownRows().isNotEmpty() &&
                        widget.height - widget.paddingTop - widget.paddingBottom == (height * density).toInt() &&
                        list!!.height >= ROOM_DP * density
                }
            }
            home.removeWidget(widget)
        }
    }

    @Test
    fun whyFeedsFailed() {
        show(news, news + mapOf(urls[2] to FeedResult.Failed(LoadFailure.HttpStatus(404)), urls[3] to failure))
        val widget = home.addWidget()
        home.waitFor("orange line", widget) { widget.text(R.id.widget_failed_line) != null }
        val window = home.open(FailuresActivity::class.java, home.onMain { widget.findViewById(R.id.widget_failed) })
        home.waitForText(text(R.string.app_http_status, urls[2], 404))
        home.waitForText(text(R.string.app_no_answer, urls[3]))
        home.waitForText(text(R.string.app_check_address))
        picture("failures")
        home.onMain { window.finish() }
    }

    /** One picture for all phones, and from Android 12 on an example with text. */
    @Test
    fun inThePhonesListOfWidgets() {
        val context = OpenedApp.targetContext
        val widget = ComponentName(context, RssWidget::class.java)
        val info = AppWidgetManager.getInstance(context).installedProviders.single { it.provider == widget }
        val image = ImageView(context)
        image.setImageDrawable(info.loadPreviewImage(context, 0))
        assertNotEquals(null, image.drawable)
        home.showAlone(image, 250, 260)
        picture("preview-image")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        assertEquals(R.layout.widget_preview, info.previewLayout)
        val example =
            home.onMain { RemoteViews(context.packageName, info.previewLayout).apply(context, FrameLayout(context)) }
        home.showAlone(example, 320, 400)
        picture("preview-example")
    }

    private fun View.middle(widget: HostView): Int =
        home.onMain {
            val at = IntArray(2).also(::getLocationInWindow)
            val from = IntArray(2).also(widget::getLocationInWindow)
            at[1] - from[1] + height / 2
        }

    companion object {
        private const val ROOM_DP = 48
        private const val DAY = 24 * 60 * 60 * 1_000L

        @JvmStatic
        @AfterClass
        fun changeBack() = PhoneLooks.changeBack()

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun looks() = PhoneLooks.entries - PhoneLooks.LARGE_TEXT_NARROW
    }
}
