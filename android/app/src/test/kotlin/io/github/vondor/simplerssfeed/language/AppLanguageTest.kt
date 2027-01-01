// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.language

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import java.util.Locale

/** Which language is shown, and that Android knows the same ones. That no text is missing checks tools/po-to-strings.py. */
class AppLanguageTest {
    private fun phone(vararg tags: String): List<Locale> = tags.map(Locale::forLanguageTag)

    private fun shown(
        chosen: AppLanguage?,
        vararg phone: String,
    ) = AppLanguage.shown(chosen, phone(*phone)).toLanguageTag()

    @Test
    fun aChosenLanguageWins() {
        AppLanguage.entries.forEach { assertEquals(it.tag, shown(it, "fr-FR", "de-DE")) }
    }

    @Test
    fun followsThePhoneWithItsRegion() {
        assertEquals("de-AT", shown(null, "de-AT"))
        assertEquals("en-GB", shown(null, "en-GB", "de-DE"))
        assertEquals("tlh", shown(null, "tlh"))
    }

    @Test
    fun aPhoneInAnUnknownLanguageShowsEnglish() {
        assertEquals("en", shown(null, "fr-FR"))
        assertEquals("en", shown(null, "ar-EG", "ja-JP"))
        assertEquals("en", shown(null))
    }

    /** As everywhere in Android, the user's second language comes before the app's default. */
    @Test
    fun thePhonesSecondLanguageCounts() = assertEquals("de-CH", shown(null, "fr-CH", "de-CH", "en-GB"))

    @Test
    fun findsTheLanguageOfWhatThePhonesSettingsStore() {
        assertEquals(AppLanguage.GERMAN, AppLanguage.of(phone("de-DE")))
        assertEquals(AppLanguage.QUENYA, AppLanguage.of(phone("qya")))
        assertEquals(null, AppLanguage.of(phone("fr")))
        assertEquals(null, AppLanguage.of(emptyList()))
    }

    @Test
    fun androidKnowsTheSameLanguages() {
        val tags = AppLanguage.entries.map { it.tag }.toSet()
        val inSettings =
            Regex("""<locale android:name="(\w+)"""").findAll(File("src/main/res/xml/locales_config.xml").readText())
        assertEquals(tags, inSettings.map { it.groupValues[1] }.toSet())
        val folders =
            File("src/main/res")
                .walk()
                .filter { it.name == "strings_generated.xml" }
                .map {
                    it.parentFile!!
                        .name
                        .removePrefix("values-")
                        .removePrefix("b+")
                }
        assertEquals(tags - "en", folders.toSet())
    }
}
