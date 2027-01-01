// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.os.SystemClock
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.vondor.simplerssfeed.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The checks of step A11. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp

    @Before
    fun start() {
        app = OpenedApp(compose)
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
    }

    @After
    fun stop() = app.close()

    /** Opens the settings from the list, so that going back leads to it. */
    private fun openSettings() {
        app.open(AppIntents.list(app.context, 1))
        app.waitFor(hasText("Morning news"))
        compose.onNode(app.button(R.string.app_settings)).performClick()
        app.waitFor(field(R.string.app_widget_title))
    }

    @Test
    fun theSearchFieldOfTheHomeScreenCanBeSwitchedOff() {
        openSettings()
        val switch = compose.onNode(isToggleable() and hasText(app.text(R.string.app_show_search)))
        switch.performScrollTo().assertIsOn().performClick()
        switch.assertIsOff()
        app.recreate()
        app.waitFor(isToggleable())
        switch.assertIsOff()
        goBack()
        app.waitUntil { !app.settings(1).showSearch }
        app.waitUntil { app.refreshes.changed.isNotEmpty() }
        assertEquals(listOf(1), app.refreshes.changed)
        // The list in the app keeps its own.
        app.waitFor(hasSetTextAction() and hasText(app.text(R.string.app_search)))
    }

    private fun field(id: Int) = hasSetTextAction() and (hasText(app.text(id)) or hasContentDescription(app.text(id)))

    private fun type(
        id: Int,
        text: String,
    ) = compose.onNode(field(id)).performScrollTo().performTextReplacement(text)

    private fun goBack() = compose.onNode(app.button(R.string.app_back)).performClick()

    private fun add(feed: Boolean) = tap(compose.onAllNodes(app.button(R.string.app_add))[if (feed) 0 else 1])

    /** Taps the button once it stays in its place: the keyboard, which comes after the typing, moves the page. */
    private fun tap(button: SemanticsNodeInteraction) {
        var place = Rect.Zero
        var since = 0L
        app.waitUntil {
            val now = button.performScrollTo().fetchSemanticsNode().boundsInWindow
            if (now != place) since = SystemClock.uptimeMillis()
            place = now
            SystemClock.uptimeMillis() - since >= STAYS_MS
        }
        button.performClick()
    }

    @Test
    fun everythingIsStoredOnGoingBack() {
        openSettings()
        app.checkControls()
        type(R.string.app_widget_title, "Evening news")
        type(R.string.app_interval, "60")
        type(R.string.app_new_feed, "news.example.org/rss")
        add(feed = true)
        compose.onNodeWithText("https://news.example.org/rss").assertIsDisplayed()
        type(R.string.app_new_pattern, "advert")
        add(feed = false)
        app.checkControls()
        assertEquals("nothing is stored before the page is left", "Morning news", app.settings(1).title)

        goBack()
        app.waitFor(hasText("Evening news"))
        val stored = app.settings(1)
        assertEquals("Evening news", stored.title)
        assertEquals(60, stored.refreshMinutes)
        assertEquals(OpenedApp.morningNews().keys + "https://news.example.org/rss", stored.feeds.toSet())
        assertEquals(listOf("advert"), stored.hiddenPatterns)
        app.waitUntil { app.refreshes.changed.isNotEmpty() }
        assertEquals(listOf(1), app.refreshes.changed)
    }

    @Test
    fun lookingAtTheSettingsChangesNothing() {
        val before = app.settings(1)
        openSettings()
        goBack()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        assertEquals(before, app.settings(1))
        assertEquals(emptyList<Int>(), app.refreshes.changed)
    }

    @Test
    fun wrongAddressesGetAHintAndAreNotAdded() {
        openSettings()
        compose.onAllNodes(app.button(R.string.app_add))[0].assertIsNotEnabled()
        val hint = app.text(R.string.app_feed_wrong)
        listOf("kde", "ftp://files.example.org/feed", "news.example.org/my feed").forEach {
            type(R.string.app_new_feed, it)
            compose.onNodeWithText(hint).assertDoesNotExist()
            compose.onNode(field(R.string.app_new_feed)).performImeAction()
            compose.onNodeWithText(hint).assertExists()
        }
        type(R.string.app_new_feed, "daily.example.org/rss")
        compose.onNodeWithText(app.text(R.string.app_feed_known)).assertExists()
        goBack()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        assertEquals(OpenedApp.morningNews().keys.toList(), app.settings(1).feeds)
    }

    @Test
    fun theHintAlsoComesWhenTheFieldIsLeft() {
        openSettings()
        type(R.string.app_new_feed, "kde")
        compose.onNode(field(R.string.app_new_feed)).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onNode(field(R.string.app_new_pattern)).performSemanticsAction(SemanticsActions.RequestFocus)
        compose.onNodeWithText(app.text(R.string.app_feed_wrong)).assertExists()
    }

    @Test
    fun theIntervalIsBroughtWithinItsLimits() {
        openSettings()
        val interval = field(R.string.app_interval)
        mapOf("5" to "15", "9999" to "1440", "" to "1440").forEach { (typed, shown) ->
            compose.onNode(interval).performSemanticsAction(SemanticsActions.RequestFocus)
            type(R.string.app_interval, typed)
            compose.onNode(interval).performImeAction()
            compose.onNode(interval).assert(hasText(shown))
        }
        type(R.string.app_interval, "5")
        goBack()
        app.waitUntil { app.refreshes.changed.isEmpty() && app.settings(1).refreshMinutes == 15 }
    }

    @Test
    fun theButtonsStepByOneAndRepeatWhileHeld() {
        openSettings()
        val interval = field(R.string.app_interval)
        val more = compose.onNodeWithContentDescription(app.text(R.string.app_interval_more))
        val less = compose.onNodeWithContentDescription(app.text(R.string.app_interval_less))
        less.performClick()
        compose.onNode(interval).assert(hasText("15"))
        more.performClick()
        more.performClick()
        compose.onNode(interval).assert(hasText("17"))
        less.performClick()
        compose.onNode(interval).assert(hasText("16"))

        // The test must hold the clock too, or it would wait until the number stops changing.
        compose.mainClock.autoAdvance = false
        more.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1_500)
        more.performTouchInput { up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        goBack()
        app.waitUntil { app.settings(1).refreshMinutes > 25 }
        assertTrue("${app.settings(1).refreshMinutes}", app.settings(1).refreshMinutes < 60)
    }

    @Test
    fun aHiddenWordActsAtOnceAndLiterally() {
        val news =
            mapOf(
                "https://news.example.org/rss" to
                    OpenedApp.loaded(
                        "News",
                        "Learning C++ in a week" to "28.12.2026 10:00",
                        "Vitamin C in winter" to "28.12.2026 09:00",
                    ),
            )
        app.addWidget(1, "Morning news", news)
        openSettings()
        type(R.string.app_new_pattern, "C++")
        add(feed = false)
        compose.onNodeWithText("C\\+\\+").assertExists()
        goBack()
        app.waitFor(hasText("Vitamin C in winter"))
        app.waitUntil { compose.onAllNodesWithText("Learning C++ in a week").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun entriesCanBeRemoved() {
        openSettings()
        val feeds = OpenedApp.morningNews().keys.toList()
        feeds.drop(1).forEach {
            val name = "${app.text(R.string.app_remove_feed)}: $it"
            compose.onNodeWithContentDescription(name).performScrollTo().performClick()
        }
        goBack()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        assertEquals(feeds.take(1), app.settings(1).feeds)
        app.waitUntil { compose.onAllNodesWithText("City library", substring = true).fetchSemanticsNodes().isEmpty() }
    }

    private fun edit(entry: String) =
        compose
            .onNodeWithContentDescription("${app.text(R.string.app_edit)}: $entry")
            .performScrollTo()
            .performClick()

    @Test
    fun entriesCanBeChanged() {
        val feeds = app.settings(1).feeds
        openSettings()
        type(R.string.app_new_pattern, "advert")
        add(feed = false)

        edit(feeds[0])
        app.checkControls()
        type(R.string.app_edit, "kde")
        tap(compose.onNode(app.button(R.string.app_ok)))
        compose.onNodeWithText(app.text(R.string.app_feed_wrong)).assertExists()
        // Turning the phone keeps the open change.
        app.recreate()
        app.waitFor(field(R.string.app_edit) and hasText("kde"))
        // Known, by another entry.
        type(R.string.app_edit, feeds[1])
        compose.onNodeWithText(app.text(R.string.app_feed_known)).assertExists()
        type(R.string.app_edit, "news.example.org/rss")
        compose.onNode(field(R.string.app_edit)).performImeAction()
        compose.onNodeWithText("https://news.example.org/rss").assertExists()

        edit(feeds[1])
        type(R.string.app_edit, "other.example.org/rss")
        tap(compose.onNode(app.button(R.string.app_cancel)))
        compose.onNodeWithText(feeds[1]).assertExists()

        // Not confirmed, but valid: it counts when the page is left.
        edit("advert")
        type(R.string.app_edit, "sponsored")
        goBack()
        app.waitUntil { app.settings(1).hiddenPatterns == listOf("sponsored") }
        assertEquals(listOf("https://news.example.org/rss") + feeds.drop(1), app.settings(1).feeds)
    }

    @Test
    fun aLongAddressIsReadInFull() {
        val address = "https://news.example.org/" + "a-very-long-part/".repeat(30) + "feed.xml"
        openSettings()
        type(R.string.app_new_feed, address)
        add(feed = true)
        // The entry in the list; the field for a new one, which held the same text, is empty again.
        compose.onNode(hasText(address) and !hasSetTextAction()).assertExists()
        compose.onNodeWithContentDescription("${app.text(R.string.app_remove_feed)}: $address").assertExists()
    }

    @Test
    fun typedButNotAddedIsStoredWhenTheAppIsLeft() {
        openSettings()
        type(R.string.app_new_feed, "news.example.org/rss")
        type(R.string.app_new_pattern, "advert")
        app.leaveToHomeScreen()
        app.waitUntil { app.refreshes.changed.isNotEmpty() }
        // From here on Android may end the app at any time.
        app.restartStorage()
        assertEquals("https://news.example.org/rss", app.settings(1).feeds.last())
        assertEquals(listOf("advert"), app.settings(1).hiddenPatterns)
    }

    @Test
    fun thePageKeepsWhatWasTypedWhenThePhoneIsTurned() {
        openSettings()
        type(R.string.app_widget_title, "Evening")
        type(R.string.app_new_feed, "news.example.org/r")
        app.recreate()
        app.waitFor(hasText("Evening"))
        compose.onNode(hasSetTextAction() and hasText("news.example.org/r")).performScrollTo().performTextInput("ss")
        goBack()
        app.waitUntil { app.settings(1).title == "Evening" }
        assertEquals(1, app.settings(1).feeds.count { "news.example.org" in it })
    }

    @Test
    fun saysSoWhenAListIsEmpty() {
        app.addWidget(1, "Morning news", emptyMap())
        openSettings()
        compose.onNodeWithText(app.text(R.string.app_no_feeds)).assertExists()
        compose.onNodeWithText(app.text(R.string.app_nothing_hidden)).assertExists()
    }

    private companion object {
        const val STAYS_MS = 300L
    }
}
