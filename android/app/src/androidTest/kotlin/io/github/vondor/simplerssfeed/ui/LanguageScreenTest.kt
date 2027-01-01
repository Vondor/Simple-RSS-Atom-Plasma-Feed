// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.vondor.simplerssfeed.PhoneLanguage
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.language.AppLanguage
import io.github.vondor.simplerssfeed.language.Languages
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The language page and the screens in each language. */
@RunWith(AndroidJUnit4::class)
class LanguageScreenTest {
    @get:Rule
    val compose = createEmptyComposeRule()
    private lateinit var app: OpenedApp

    @Before
    fun start() {
        app = OpenedApp(compose)
        app.addWidget(1, "Morning news", OpenedApp.morningNews())
    }

    @After
    fun stop() {
        try {
            app.close()
        } finally {
            PhoneLanguage.reset()
        }
    }

    private fun text(
        language: AppLanguage,
        id: Int,
    ) = PhoneLanguage.texts(language).getString(id)

    private fun choose(name: String) {
        app.waitFor(hasText(name) and hasClickAction())
        compose.onNode(hasText(name) and hasClickAction()).performScrollTo().performClick()
    }

    private fun openLanguages(shown: AppLanguage) {
        val row = hasText(text(shown, R.string.app_language)) and hasClickAction()
        app.waitFor(row)
        compose.onNode(row).performClick()
        app.waitFor(hasText(AppLanguage.QUENYA.ownName) and hasClickAction())
    }

    @Test
    fun eachLanguageActsAtOnceAndBackToThePhones() {
        app.open()
        openLanguages(AppLanguage.ENGLISH)
        app.checkControls()
        compose.onNode(hasText("Same as phone") and hasClickAction()).assertIsSelected()
        app.picture("app-language")

        // English last: until then its text would prove nothing.
        val order = listOf(AppLanguage.GERMAN, AppLanguage.KLINGON, AppLanguage.QUENYA, AppLanguage.ENGLISH)
        order.forEach { language ->
            choose(language.ownName)
            app.waitFor(hasText(text(language, R.string.app_language_phone)) and hasClickAction())
            compose.onNode(hasText(language.ownName) and hasClickAction()).assertIsSelected()
            assertEquals(language, Languages.chosen(app.context))
        }

        choose(AppLanguage.GERMAN.ownName)
        choose("Wie auf dem Handy")
        app.waitFor(hasText("Same as phone") and hasClickAction())
        assertEquals(null, Languages.chosen(app.context))
        // The page before has changed as well.
        compose.onNode(app.button(R.string.app_back)).performClick()
        app.waitForText(R.string.app_add_another)
    }

    @Test
    fun theStartScreenInEachLanguage() {
        AppLanguage.entries.forEach { language ->
            // Otherwise Android would build the window of the language before anew, just for closing it.
            app.closeWindow()
            Languages.choose(app.context, language)
            app.open()
            app.waitFor(hasText(text(language, R.string.app_add_another)))
            compose.onNodeWithText(language.ownName, useUnmergedTree = true).assertIsDisplayed()
            app.picture("app-start-${language.tag}")
            app.open(AppIntents.settings(app.context, 1))
            app.waitFor(hasText(text(language, R.string.app_feeds)))
            app.checkControls()
            app.picture("app-settings-${language.tag}")
        }
        assertNotEquals(
            text(AppLanguage.KLINGON, R.string.app_feeds),
            text(AppLanguage.QUENYA, R.string.app_feeds),
        )
    }

    @Test
    fun aPhoneInAnUnknownLanguageShowsEnglish() {
        PhoneLanguage.pretend("fr-FR")
        app.open()
        app.waitFor(hasText("Add another widget"))
        PhoneLanguage.pretend("de-AT", "en-US")
        app.open()
        app.waitFor(hasText("Weiteres Widget hinzufügen"))
        compose.onNodeWithText("Wie auf dem Handy", useUnmergedTree = true).assertIsDisplayed()
    }

    /** The phone's region decides, not the language of the texts. */
    @Test
    fun datesStayThoseOfThePhone() {
        val day = OpenedApp.time("29.12.2026 16:10")
        val later = OpenedApp.time("31.12.2026 12:00")
        PhoneLanguage.pretend("en-US")
        val phone = ShownTimes(app.context).updated(day, later)
        Languages.choose(app.context, AppLanguage.GERMAN)
        assertEquals(phone, ShownTimes(app.context).updated(day, later))
        PhoneLanguage.pretend("de-DE")
        Languages.choose(app.context, AppLanguage.ENGLISH)
        val german = ShownTimes(app.context).updated(day, later)
        assertEquals(german, "29.12.26", german.substringBefore(' '))
        assertNotEquals(phone, german)
    }
}
