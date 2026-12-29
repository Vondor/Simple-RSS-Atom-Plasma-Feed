// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.widget.FakeBrowser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The checks of step A10, and what the list says when feeds fail. */
@RunWith(AndroidJUnit4::class)
class ListScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp
    private val browser = FakeBrowser()
    private val searchField = hasSetTextAction()

    @Before
    fun start() {
        app = OpenedApp(compose)
        browser.install()
    }

    @After
    fun stop() {
        browser.remove()
        app.close()
    }

    private fun openList(search: Boolean = false) = app.open(AppIntents.list(app.context, 1, search))

    private fun shows(text: String) = compose.onNodeWithText(text, substring = true).assertIsDisplayed()

    private fun waitForGone(text: String) =
        app.waitUntil { compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isEmpty() }

    @Test
    fun typingNarrowsTheListAtOnce() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        openList()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        app.checkControls()

        // In the source of one article and in the title of none.
        compose.onNode(searchField).performTextInput("GARDEN")
        waitForGone("Plasma 6.6")
        shows("How to grow tomatoes")
        shows("Winter care for lemon trees")
        app.checkControls()
        // In a title.
        compose.onNode(app.button(R.string.app_clear_search)).performClick()
        compose.onNode(searchField).performTextInput("night train")
        waitForGone("tomatoes")
        shows("New night train")

        compose.onNode(searchField).performTextInput(" xyz")
        app.waitForText(R.string.app_nothing_found)
        compose.onNode(app.button(R.string.app_clear_search)).performClick()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        compose.onNode(app.button(R.string.app_clear_search)).assertDoesNotExist()
    }

    @Test
    fun theKeyboardOpensOnlyFromTheSearchFieldOfTheWidget() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        openList(search = true)
        waitForKeyboard()
        compose.onNode(searchField).assertIsFocused()

        openList()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        compose.onNode(searchField).assertIsNotFocused()
        app.waitUntil { !keyboardIsOpen() }
    }

    private fun waitForKeyboard() =
        try {
            app.waitUntil { keyboardIsOpen() }
        } catch (late: ComposeTimeoutException) {
            val state =
                OpenedApp.shell("dumpsys input_method").lines().filter { line ->
                    KEYBOARD_STATE.any { it in line }
                }
            val field =
                compose
                    .onNode(searchField)
                    .fetchSemanticsNode()
                    .config
                    .getOrNull(SemanticsProperties.Focused)
            throw AssertionError("no keyboard, field focused: $field\n" + state.joinToString("\n") { it.trim() }, late)
        }

    private fun keyboardIsOpen() = "mInputShown=true" in OpenedApp.shell("dumpsys input_method")

    @Test
    fun theSearchStaysWhenThePhoneIsTurnedAndAfterARefresh() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        openList()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        compose.onNode(searchField).performTextInput("garden")
        waitForGone("Plasma 6.6")

        app.recreate()
        app.waitFor(hasText("How to grow tomatoes", substring = true))
        compose.onNode(searchField).assert(hasText("garden"))
        waitForKeyboard()
        compose.onNode(searchField).assertIsFocused()
        compose.onNodeWithText("Plasma 6.6", substring = true).assertDoesNotExist()

        compose.onNode(app.button(R.string.app_refresh)).performClick()
        compose.runOnIdle { assertEquals(listOf(1), app.refreshes.asked) }
        val news =
            OpenedApp.morningNews() +
                (
                    "https://example.org/feed" to
                        OpenedApp.loaded("Kitchen Letter", "Soup from the garden" to "29.12.2026 05:00")
                )
        app.addWidget(1, "Morning news", news)
        app.waitFor(hasText("Soup from the garden"))
        compose.onNode(searchField).assert(hasText("garden"))
        compose.onNodeWithText("Plasma 6.6", substring = true).assertDoesNotExist()
    }

    @Test
    fun theSearchKeyEndsTypingAlsoAfterThePhoneWasTurned() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        openList(search = true)
        waitForKeyboard()
        compose.onNode(searchField).performTextInput("garden")
        compose.onNode(searchField).performImeAction()
        app.waitUntil { !keyboardIsOpen() }

        app.recreate()
        app.waitFor(hasText("How to grow tomatoes", substring = true))
        compose.onNode(searchField).assert(hasText("garden")).assertIsNotFocused()
        assertFalse(keyboardIsOpen())
    }

    @Test
    fun aTapOpensWebPagesOnly() {
        val good = Article("Good", "News", 2, "", "https://news.example.org/good")
        val bad = Article("Bad", "News", 1, "", "javascript:alert(1)")
        app.addWidget(1, "", mapOf("https://news.example.org/rss" to FeedResult.Loaded(listOf(good, bad))))
        openList()
        app.waitFor(hasText("Good"))
        compose.onNodeWithText("Bad").assert(SemanticsMatcher("no button") { !hasClickAction().matches(it) })
        compose.onNodeWithText("Good").performClick()
        app.waitUntil { browser.opened.isNotEmpty() }
        assertEquals(listOf("https://news.example.org/good"), browser.opened)
        // Without a title of its own the widget is named after its feed.
        shows("news.example.org")
    }

    @Test
    fun saysWhichFeedFailedAndWhy() {
        val feeds = OpenedApp.morningNews() + ("https://example.org/feed" to FeedResult.Failed(LoadFailure.NoAnswer))
        app.addWidget(1, "Morning news", feeds)
        openList()
        val line = app.context.resources.getQuantityString(R.plurals.app_failed, 1, 1, 4)
        app.waitFor(hasText(line))
        shows("Plasma 6.6")
        app.checkControls()
        compose.onNodeWithText(line).performClick()
        app.waitForText(R.string.app_no_answer, "https://example.org/feed")
        compose.onNodeWithText(app.text(R.string.app_check_address)).assertIsDisplayed()
        app.picture("list-failure")
        compose.onNodeWithText(app.text(R.string.app_close)).performClick()
        compose.onNodeWithText(app.text(R.string.app_check_address)).assertDoesNotExist()

        compose.onNodeWithText(line).performClick()
        compose.onNodeWithText(app.text(R.string.app_settings)).performClick()
        app.waitFor(hasText(app.text(R.string.app_widget_title)))
    }

    @Test
    fun keepsTheArticlesAndTheirAgeWithoutAConnection() {
        val old = OpenedApp.time("24.11.2026 04:45")
        app.addWidget(1, "Morning news", OpenedApp.morningNews(), at = old)
        app.addWidget(
            1,
            "Morning news",
            OpenedApp.morningNews().mapValues { FeedResult.Failed(LoadFailure.NoConnection) },
        )
        openList()
        val time = ShownTimes(app.context).updated(old)
        assertTrue("an old time has its date: $time", "24" in time)
        app.waitForText(R.string.app_all_failed_showing, time)
        shows("Plasma 6.6")
    }

    @Test
    fun saysSoWhenThereIsNothing() {
        app.addWidget(1, "", emptyMap())
        openList()
        app.waitForText(R.string.app_no_articles)
        app.waitForText(R.string.app_last_updated, app.text(R.string.app_no_sources))
    }

    @Test
    fun theLastOfTwoThousandArticlesCanBeReached() {
        val feeds =
            List(20) { feed ->
                val articles = Array(100) { "Article ${feed * 100 + it}" to "28.12.2026 10:00" }
                "https://news.example.org/$feed" to OpenedApp.loaded("Feed $feed", *articles)
            }.toMap()
        app.addWidget(1, "Much", feeds)
        openList()
        app.waitFor(hasText("Article 0"))
        compose.onNode(OpenedApp.anyList).performScrollToNode(hasText("Article 1999"))
        compose.onNodeWithText("Article 1999").assertIsDisplayed()
    }

    @Test
    fun aWidgetThatIsGoneOpensTheStartScreen() {
        app.open(AppIntents.list(app.context, 99))
        app.waitForText(R.string.app_start_heading)
    }

    private companion object {
        /** The lines of Android's report that say why no keyboard is open. */
        val KEYBOARD_STATE =
            listOf("mCurFocusedWindow", "mCurClient", "mServedView", "mShowRequested", "mInputShown", "mCurMethodId")
    }
}
