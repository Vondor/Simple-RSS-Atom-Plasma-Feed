// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.KeyEvent
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.language.AppLanguage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The checks of step A14: what a screen reader and a keyboard get. PicturesTest checks large text. */
@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp

    @Before
    fun start() {
        app = OpenedApp(compose)
    }

    @After
    fun stop() = app.close()

    private fun openList(search: Boolean = false) {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        app.open(AppIntents.list(app.context, 1, search))
        app.waitFor(hasText("Plasma 6.6", substring = true))
    }

    private fun openSettings() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        app.open(AppIntents.settings(app.context, 1))
        app.waitFor(isToggleable())
    }

    private fun hasRole(role: Role) = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)

    private val isAnnounced = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun anArticleIsReadAsOne() {
        openList()
        val date =
            ShownTimes(app.context).of(
                OpenedApp
                    .morningNews()
                    .values
                    .articles()
                    .first(),
            )
        compose
            .onNodeWithText("Plasma 6.6 released with many small fixes")
            .assert(hasText("KDE Announcements - $date"))
    }

    private fun Collection<FeedResult<LoadFailure>>.articles() =
        filterIsInstance<FeedResult.Loaded>().flatMap { it.articles }

    @Test
    fun headingsAreMarked() {
        app.open()
        app.waitForText(R.string.app_start_heading)
        listOf(R.string.app_name, R.string.app_start_heading).forEach {
            compose.onNode(isHeading() and hasText(app.text(it))).assertExists()
        }
        openSettings()
        listOf(R.string.app_settings, R.string.app_feeds, R.string.app_hidden).forEach {
            compose.onNode(isHeading() and hasText(app.text(it))).assertExists()
        }
        val feeds = OpenedApp.morningNews() + ("https://example.org/feed" to FeedResult.Failed(LoadFailure.NoAnswer))
        app.addWidget(1, "Morning news", feeds)
        app.open(AppIntents.list(app.context, 1))
        val line = app.context.resources.getQuantityString(R.plurals.app_failed, 1, 1, 4)
        app.waitFor(hasText(line))
        compose.onNodeWithText(line).performClick()
        app.waitFor(hasAnyAncestor(isDialog()) and isHeading() and hasText(line))
    }

    @Test
    fun aPageSaysItsNameWhenItOpens() {
        openList()
        app.waitFor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "Morning news"))
        compose.onNode(app.button(R.string.app_settings)).performClick()
        app.waitFor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, app.text(R.string.app_settings)))
    }

    @Test
    fun switchesChoicesAndStepsSayWhatTheyAre() {
        openSettings()
        compose.onNode(isToggleable()).assert(hasRole(Role.Switch) and hasText(app.text(R.string.app_show_search)))
        val more = compose.onNode(hasContentDescription(app.text(R.string.app_interval_more)))
        val minutes = { count: Int ->
            "$count " + app.context.resources.getQuantityString(R.plurals.app_minutes, count)
        }
        more.performScrollTo().assert(hasRole(Role.Button) and hasStateDescription(minutes(15)))
        more.performClick()
        more.assert(hasStateDescription(minutes(16)))

        app.open()
        app.waitForText(R.string.app_language)
        compose.onNodeWithText(app.text(R.string.app_language)).performClick()
        app.waitFor(isSelectable())
        val choices = compose.onAllNodes(isSelectable() and hasRole(Role.RadioButton)).fetchSemanticsNodes()
        assertEquals(AppLanguage.entries.size + 1, choices.size)
        assertEquals(1, choices.count { it.config[SemanticsProperties.Selected] })
    }

    @Test
    fun changesAreAnnounced() {
        openList()
        compose.onNode(hasSetTextAction()).performTextInput("xyz")
        app.waitForText(R.string.app_nothing_found)
        compose.onNodeWithText(app.text(R.string.app_nothing_found)).assert(isAnnounced)
        compose.onNode(app.button(R.string.app_refresh)).performClick()
        app.waitFor(app.button(R.string.app_refresh) and hasStateDescription(app.text(R.string.app_refreshing)))

        openSettings()
        val address = hasSetTextAction() and hasText(app.text(R.string.app_new_feed))
        compose.onNode(address).performScrollTo().performTextInput("daily.example.org/rss")
        app.waitForText(R.string.app_feed_known)
        compose.onNodeWithText(app.text(R.string.app_feed_known)).assert(isAnnounced)
    }

    private fun press(key: Int) {
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(key)
        compose.waitForIdle()
    }

    private fun waitForWindow() {
        app.waitUntil {
            var isInFront = false
            app.onActivity { isInFront = it.hasWindowFocus() }
            isInFront
        }
    }

    /** Pages of text have nothing to press, so the arrow keys scroll them. */
    @Test
    fun theArrowKeysReachTheEndOfAPageOfText() {
        app.open()
        app.waitForText(R.string.app_about_row)
        compose.onNodeWithText(app.text(R.string.app_about_row)).performClick()
        app.waitFor(app.button(R.string.app_privacy))
        compose.onNode(app.button(R.string.app_privacy)).performScrollTo().performClick()
        app.waitForText(R.string.app_privacy_links)
        // On its side the phone shows only a part of the page.
        turnOnItsSide()
        waitForWindow()
        val last = compose.onNodeWithText(app.text(R.string.app_privacy_links_title))
        repeat(MOST_KEYS) { if (!last.isDisplayed()) press(KeyEvent.KEYCODE_DPAD_DOWN) }
        last.assertIsDisplayed()
        repeat(MOST_KEYS) {
            if (!compose.onNode(app.button(R.string.app_back) and isFocused()).isDisplayed()) {
                press(KeyEvent.KEYCODE_DPAD_UP)
            }
        }
        compose.onNode(app.button(R.string.app_back) and isFocused()).assertIsDisplayed()
    }

    @Test
    fun theTabKeyReachesEverythingInTheSettings() {
        openSettings()
        waitForWindow()
        val end = compose.onNode(hasText(app.text(R.string.app_hidden_hint)) and isFocused())
        val reached = mutableSetOf<Int>()
        repeat(MOST_KEYS) {
            if (!end.isDisplayed()) {
                press(KeyEvent.KEYCODE_TAB)
                reached += compose.onAllNodes(isFocused()).fetchSemanticsNodes().map { it.id }
            }
        }
        end.assertIsDisplayed()
        // Back, title, switch, interval with two buttons, four feeds, a new one, and a new word; "Add" is off while empty.
        assertTrue("only ${reached.size} reached", reached.size >= 12)
    }

    private fun turnOnItsSide() {
        app.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        app.waitUntil {
            var isOnItsSide = false
            app.onActivity {
                isOnItsSide = it.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            }
            isOnItsSide
        }
    }

    /** With the phone on its side, a keyboard leaves the least room. */
    @Test
    fun nothingLiesUnderTheBarsOrTheKeyboard() {
        openList(search = true)
        turnOnItsSide()
        var free = IntArray(0)
        app.waitUntil {
            app.onActivity { activity ->
                val window = activity.window.decorView
                val insets = ViewCompat.getRootWindowInsets(window)
                val types =
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or
                        WindowInsetsCompat.Type.ime()
                free =
                    if (insets?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
                        insets.getInsets(types).run {
                            intArrayOf(left, top, window.width - right, window.height - bottom)
                        }
                    } else {
                        IntArray(0)
                    }
            }
            free.isNotEmpty()
        }
        compose.waitForIdle()
        app.picture("list-search-on-its-side")
        val field = compose.onNode(hasSetTextAction()).fetchSemanticsNode()
        val (left, top, right, bottom) = free.map { it.toFloat() }
        val shown = field.boundsInWindow
        val message = "$shown of ${field.size} in ${free.toList()}"
        assertTrue(message, shown.left >= left && shown.top >= top && shown.right <= right && shown.bottom <= bottom)
        // What is cut off would be missing in its height.
        assertTrue(message, shown.height >= field.size.height - 1)
    }

    private companion object {
        const val MOST_KEYS = 60
    }
}
