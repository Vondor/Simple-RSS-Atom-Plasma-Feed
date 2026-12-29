// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Intent
import android.content.res.Configuration
import android.os.SystemClock
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.MainActivity
import io.github.vondor.simplerssfeed.R
import org.junit.After
import org.junit.AfterClass
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Takes a picture of every screen, in light and dark and with the largest text, and checks that nothing is cut off. */
@RunWith(Parameterized::class)
class PicturesTest(
    private val look: String,
    private val night: String,
    private val textSize: String,
) {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp

    @Before
    fun change() {
        app = OpenedApp(compose)
        looks(night, textSize)
        val mode = if (night == "yes") Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        val end = SystemClock.uptimeMillis() + 20_000
        while (configuration().run {
                uiMode and Configuration.UI_MODE_NIGHT_MASK != mode ||
                    fontScale != textSize.toFloat()
            }
        ) {
            check(SystemClock.uptimeMillis() < end) { "the phone did not change to $look: ${configuration()}" }
            SystemClock.sleep(100)
        }
        // The system draws itself anew too, and may build a window that opens meanwhile a second time.
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(1_500, 60_000)
    }

    private fun configuration() = app.context.applicationContext.resources.configuration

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
        compose.onNode(app.button(R.string.app_add_widget)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(app.text(R.string.app_about_row)).assertIsDisplayed()
        morningNews()
        app.open()
        app.waitForText(R.string.app_add_another)
        picture("start-widgets")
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
        app.checkControls()
        compose.onNode(OpenedApp.anyList).performScrollToNode(hasText("Bread without kneading", substring = true))
    }

    @Test
    fun settings() {
        morningNews()
        app.open(AppIntents.settings(app.context, 1))
        app.waitFor(hasSetTextAction())
        picture("settings")
        app.checkControls()
        compose.onNodeWithText(app.text(R.string.app_hidden_hint)).performScrollTo().assertIsDisplayed()
        picture("settings-end")
    }

    @Test
    fun about() {
        app.open(Intent(app.context, MainActivity::class.java))
        app.waitForText(R.string.app_about_row)
        compose.onNodeWithText(app.text(R.string.app_about_row)).performClick()
        app.waitForText(R.string.app_licence_short)
        picture("about")
        listOf(
            R.string.app_licence to "licence",
            R.string.app_privacy to "privacy",
            R.string.app_libraries to "libraries",
        ).forEach { (row, name) ->
            app.waitFor(app.button(row))
            compose.onNode(app.button(row)).performScrollTo().performClick()
            app.waitFor(app.button(R.string.app_back))
            // The long texts come from a file a moment later.
            if (name == "licence") app.waitFor(hasText("Additional permission for app stores"))
            picture(name)
            compose.onNode(app.button(R.string.app_back)).performClick()
        }
    }

    companion object {
        private fun looks(
            night: String,
            textSize: String,
        ) {
            OpenedApp.shell("cmd uimode night $night")
            OpenedApp.shell("settings put system font_scale $textSize")
        }

        @JvmStatic
        @AfterClass
        fun changeBack() = looks("no", "1.0")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun looks() =
            listOf(
                arrayOf("light", "no", "1.0"),
                arrayOf("dark", "yes", "1.0"),
                arrayOf("large-text", "no", "2.0"),
            )
    }
}
