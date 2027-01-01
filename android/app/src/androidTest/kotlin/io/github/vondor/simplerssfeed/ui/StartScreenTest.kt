// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Intent
import android.os.SystemClock
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import io.github.vondor.simplerssfeed.BuildConfig
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.widget.FakeBrowser
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The checks of step A12. */
@RunWith(AndroidJUnit4::class)
class StartScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp
    private val browser = FakeBrowser()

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

    private fun feedsLine(
        feeds: Int,
        time: Long,
    ) = app.context.resources.getQuantityString(
        R.plurals.app_feeds_updated,
        feeds,
        feeds,
        ShownTimes(app.context).updated(time),
    )

    /** Android ended the app in the background, and the widget opens it again: the new intent comes before any drawing. */
    @Test
    fun opensFromTheWidgetAfterAndroidEndedTheApp() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        app.open()
        app.waitFor(hasText("Morning news"))
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val early =
            ActivityLifecycleCallback { activity, stage ->
                if (stage == Stage.CREATED) {
                    instrumentation.callActivityOnNewIntent(activity, AppIntents.list(app.context, 1, false))
                }
            }
        instrumentation.runOnMainSync { monitor.addLifecycleCallback(early) }
        try {
            app.recreate()
        } finally {
            instrumentation.runOnMainSync { monitor.removeLifecycleCallback(early) }
        }
        app.waitFor(hasText("How to grow tomatoes", substring = true))
    }

    @Test
    fun saysWhenFeedsCouldNotBeLoaded() {
        val feeds =
            mapOf<String, FeedResult<LoadFailure>>(
                "https://example.org/feed" to FeedResult.Failed(LoadFailure.NoAnswer),
            )
        app.addWidget(1, "Broken news", feeds)
        app.open()
        app.waitForText(R.string.app_all_failed)
    }

    @Test
    fun theFirstStepAddsAWidget() {
        app.open()
        app.waitForText(R.string.app_start_heading)
        app.checkControls()
        compose.onNode(app.button(R.string.app_add_widget)).performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, app.widgets.asked) }

        // The home screen has added it: the list of widgets comes by itself.
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        compose.mainClock.advanceTimeBy(2_000)
        app.waitForText(R.string.app_add_another)
        compose.onNodeWithText("Morning news").assertIsDisplayed()
    }

    @Test
    fun theHintStaysWhereTheHomeScreenCannotAdd() {
        app.widgets.canAdd = false
        app.open()
        app.waitForText(R.string.app_add_by_hand, app.text(R.string.app_name))
        compose.onNode(app.button(R.string.app_add_widget)).assertDoesNotExist()
        app.addWidget(1, "", OpenedApp.morningNews())
        app.open()
        app.waitForText(R.string.app_add_by_hand, app.text(R.string.app_name))
        compose.onNode(app.button(R.string.app_add_another)).assertDoesNotExist()
    }

    @Test
    fun theCardOpensTheListAndTheSymbolTheSettings() {
        val now = System.currentTimeMillis()
        app.addWidget(1, "Morning news", OpenedApp.morningNews(), now)
        app.addWidget(2, "", OpenedApp.morningNews().filterKeys { "garden" in it }, now)
        app.open()
        app.waitFor(hasText(feedsLine(4, now), substring = true))
        compose.onNodeWithText(feedsLine(1, now), substring = true).assertIsDisplayed()
        app.checkControls()

        compose.onNodeWithText("Morning news").performClick()
        app.waitFor(hasText("Plasma 6.6", substring = true))
        compose.onNode(app.button(R.string.app_back)).performClick()
        // Without a title it is named after its feed.
        app.waitFor(hasText("garden.example.org"))
        val settings = app.text(R.string.app_settings_of, "garden.example.org")
        compose.onNodeWithContentDescription(settings).performClick()
        app.waitFor(hasSetTextAction())
        compose.onNodeWithText("https://garden.example.org/atom.xml").assertExists()
    }

    @Test
    fun theIconLeadsToTheWidgetsAndNotToTheLastList() {
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
        app.open(AppIntents.list(app.context, 1))
        app.waitFor(hasText("Plasma 6.6", substring = true))
        app.onActivity { activity ->
            val icon = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, icon)
        }
        app.waitForText(R.string.app_add_another)
        app.onActivity { activity ->
            val settings = AppIntents.settings(activity, 1)
            InstrumentationRegistry.getInstrumentation().callActivityOnNewIntent(activity, settings)
        }
        app.waitForText(R.string.app_interval)
    }

    @Test
    fun aboutShowsTheVersionAndOpensItsPages() {
        openAbout()
        app.checkControls()
        val installed =
            app.context.packageManager
                .getPackageInfo(app.context.packageName, 0)
                .versionName!!
        compose.onNodeWithText(app.text(R.string.app_version, installed)).assertExists()

        row(R.string.app_licence)
        app.waitFor(hasText("Additional permission for app stores"))
        compose.onNode(OpenedApp.anyList).performScrollToNode(hasText("END OF TERMS AND CONDITIONS", substring = true))
        compose.onNode(app.button(R.string.app_back)).performClick()

        row(R.string.app_privacy)
        app.waitForText(R.string.app_privacy_net)
        compose.onNodeWithText(app.text(R.string.app_privacy_links)).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(app.text(R.string.app_privacy_contact)).performScrollTo().assertIsDisplayed()
        row(R.string.app_privacy_full)
        app.waitUntil { browser.opened.size == 1 }
        compose.onNode(app.button(R.string.app_back)).performClick()

        row(R.string.app_source_code)
        app.waitUntil { browser.opened.size == 2 }
        row(R.string.app_problem)
        app.waitUntil { browser.opened.size == 3 }
        assertEquals(
            listOf(BuildConfig.PRIVACY_URL, BuildConfig.REPOSITORY_URL, BuildConfig.ISSUES_URL),
            browser.opened,
        )
    }

    @Test
    fun everyLibraryInTheAppIsShown() {
        openAbout()
        row(R.string.app_libraries)
        val libraries = app.context.libraries()
        app.waitFor(hasText(libraries.first().name))
        (libraries.filterIndexed { index, _ -> index % 9 == 0 } + libraries.last()).forEach {
            compose.onNode(OpenedApp.anyList).performScrollToNode(hasText(it.name))
        }
        compose.onNode(OpenedApp.anyList).performScrollToNode(hasText("Apache License Version 2.0", substring = true))
    }

    private fun openAbout() {
        app.open()
        app.waitForText(R.string.app_start_heading)
        compose.onNodeWithText(app.text(R.string.app_about_row)).performClick()
        app.waitForText(R.string.app_about)
    }

    private fun row(id: Int) =
        compose
            .onNode(app.button(id))
            .performScrollTo()
            .assertHasClickAction()
            .performClick()

    /** With the emulator's real home screen: its dialog opens over the app. */
    @Test
    fun thePhonesOwnDialogOpens() {
        AppParts.create = AppParts::ofPhone
        assumeTrue("this home screen has no such dialog", AppParts.ofPhone(app.context).widgets.canAdd)
        app.open()
        app.waitFor(app.button(R.string.app_add_widget) or app.button(R.string.app_add_another))
        val button =
            if (compose.onAllNodesWithText(app.text(R.string.app_add_widget)).fetchSemanticsNodes().isEmpty()) {
                R.string.app_add_another
            } else {
                R.string.app_add_widget
            }
        compose.onNode(app.button(button)).performScrollTo().performClick()
        // Asked as adb: the app itself may not see which home screen the phone has.
        val home =
            OpenedApp
                .shell("cmd package resolve-activity --brief -a ${Intent.ACTION_MAIN} -c ${Intent.CATEGORY_HOME}")
                .trim()
                .lines()
                .last()
                .substringBefore('/')
        val end = SystemClock.uptimeMillis() + 30_000
        while (home !in focusedWindow()) {
            check(SystemClock.uptimeMillis() < end) { "the dialog of $home did not open: ${focusedWindow()}" }
            SystemClock.sleep(200)
        }
        app.picture("start-phone-dialog")
        // Not added: this home screen would keep it for all other tests.
        OpenedApp.shell("input keyevent KEYCODE_BACK")
    }

    private fun focusedWindow() =
        OpenedApp
            .shell("dumpsys window")
            .lines()
            .filter { "mCurrentFocus" in it }
            .joinToString()
}
