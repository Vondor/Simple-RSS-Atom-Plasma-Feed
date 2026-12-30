// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import io.github.vondor.simplerssfeed.MainActivity
import io.github.vondor.simplerssfeed.PhoneLooks
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import org.junit.After
import org.junit.AfterClass
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Takes a picture of every screen, in light and dark and with the largest text, also on a narrow phone, and checks that nothing is cut off. */
@RunWith(Parameterized::class)
class PicturesTest(
    private val look: PhoneLooks,
) {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp

    @Before
    fun change() {
        app = OpenedApp(compose)
        look.set()
    }

    @After
    fun close() = app.close()

    private fun morningNews() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews(), hidden = listOf("sponsored|advert"))
        app.addWidget(2, "Garden", OpenedApp.morningNews().filterKeys { "garden" in it || "daily" in it })
    }

    private fun picture(name: String) = app.picture("app-$name-$look")

    @Test
    fun start() {
        app.open()
        app.waitForText(R.string.app_start_heading)
        picture("start-first")
        app.checkNothingIsCutOff()
        app.checkControls()
        compose.onNode(app.button(R.string.app_add_widget)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(app.text(R.string.app_about_row)).assertIsDisplayed()
        morningNews()
        app.open()
        app.waitForText(R.string.app_add_another)
        picture("start-widgets")
        app.checkNothingIsCutOff()
        app.checkControls()
        compose.onNode(app.button(R.string.app_add_another)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun list() {
        morningNews()
        app.open(AppIntents.list(app.context, 1, search = true))
        app.waitFor(hasText("Plasma 6.6", substring = true))
        compose.onNode(hasSetTextAction()).performTextInput("garden")
        app.waitUntil { compose.onAllNodes(hasText("Plasma 6.6", substring = true)).fetchSemanticsNodes().isEmpty() }
        picture("list-search")
        app.open(AppIntents.list(app.context, 1))
        app.waitFor(hasText("Plasma 6.6", substring = true))
        picture("list")
        app.checkNothingIsCutOff()
        app.checkControls()
        compose.onNode(OpenedApp.anyList).performScrollToNode(hasText("Bread without kneading", substring = true))
    }

    @Test
    fun settings() {
        morningNews()
        app.open(AppIntents.settings(app.context, 1))
        app.waitFor(hasSetTextAction())
        picture("settings")
        app.checkNothingIsCutOff()
        app.checkControls()
        compose.onNodeWithText(app.text(R.string.app_hidden_hint)).performScrollTo().assertIsDisplayed()
        picture("settings-end")
    }

    @Test
    fun language() {
        app.open()
        app.waitForText(R.string.app_language)
        compose.onNodeWithText(app.text(R.string.app_language)).performClick()
        app.waitFor(isSelected())
        picture("language")
        app.checkNothingIsCutOff()
        app.checkControls()
    }

    @Test
    fun failures() {
        val feeds = OpenedApp.morningNews().mapValues { FeedResult.Failed(LoadFailure.NoAnswer) }
        app.addWidget(1, "Morning news", feeds)
        app.open(AppIntents.list(app.context, 1))
        val line = app.context.resources.getQuantityString(R.plurals.app_failed, 4, 4, 4)
        app.waitFor(hasText(line))
        app.checkNothingIsCutOff()
        compose.onNodeWithText(line).performClick()
        app.waitForText(R.string.app_check_address)
        picture("failures")
        app.checkNothingIsCutOff()
        app.checkControls()
        compose.onNodeWithText(app.text(R.string.app_check_address)).performScrollTo().assertIsDisplayed()
        compose.onNode(app.button(R.string.app_close)).assertIsDisplayed()
    }

    @Test
    fun longTexts() {
        assumeTrue(look.isTextLarge)
        val title = "Morning news from everywhere in the world and from the garden behind the house"
        val address = "https://news.example.org/" + "a-long-part/".repeat(12) + "feed.xml"
        val source = "News from the northern and southern quarters of the city and all its villages"
        val article = "The city library opens on Sundays from January" to "29.12.2026 04:10"
        app.addWidget(1, title, mapOf(address to OpenedApp.loaded(source, article)))
        app.open()
        app.waitFor(hasText(title))
        app.checkNothingIsCutOff()
        app.open(AppIntents.list(app.context, 1))
        app.waitFor(hasText(source, substring = true))
        picture("list-long-texts")
        app.checkNothingIsCutOff()
        app.checkControls()
        app.open(AppIntents.settings(app.context, 1))
        app.waitFor(hasText(address))
        picture("settings-long-texts")
        app.checkNothingIsCutOff()
        app.checkControls()
    }

    @Test
    fun about() {
        app.open(Intent(app.context, MainActivity::class.java))
        app.waitForText(R.string.app_about_row)
        compose.onNodeWithText(app.text(R.string.app_about_row)).performClick()
        app.waitForText(R.string.app_licence_short)
        picture("about")
        app.checkNothingIsCutOff()
        app.checkControls()
        listOf(
            R.string.app_licence to "licence",
            R.string.app_privacy to "privacy",
            R.string.app_log to "refresh-log",
            R.string.app_libraries to "libraries",
        ).forEach { (row, name) ->
            app.waitFor(app.button(row))
            compose.onNode(app.button(row)).performScrollTo().performClick()
            app.waitFor(app.button(R.string.app_back))
            // The long texts come from a file a moment later.
            if (name == "licence") app.waitInList(hasText("Additional permission for app stores"))
            picture(name)
            app.checkNothingIsCutOff()
            app.checkControls()
            compose.onNode(app.button(R.string.app_back)).performClick()
        }
    }

    companion object {
        @JvmStatic
        @AfterClass
        fun changeBack() = PhoneLooks.changeBack()

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun looks() = PhoneLooks.entries
    }
}
