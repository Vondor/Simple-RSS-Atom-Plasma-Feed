// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.language

import java.util.Locale

/**
 * The languages the app has, in the order of the language page. A new one also
 * needs its folder of texts and a line in res/xml/locales_config.xml.
 *
 * @property tag names it for Android
 * @property ownName what it calls itself, so that everybody finds the own one
 */
internal enum class AppLanguage(
    val tag: String,
    val ownName: String,
) {
    GERMAN("de", "Deutsch"),
    ENGLISH("en", "English"),
    KLINGON("tlh", "tlhIngan Hol"),
    QUENYA("qya", "Quenya"),
    ;

    val locale: Locale get() = Locale.forLanguageTag(tag)

    companion object {
        /** The first of [locales] the app has, whatever its region, or null. */
        fun of(locales: List<Locale>): AppLanguage? = locales.firstNotNullOfOrNull(::of)

        private fun of(locale: Locale) = entries.find { it.tag == locale.language }

        /**
         * What the app's texts are shown in.
         *
         * @param chosen null for the same as the phone
         * @param phone the phone's languages, the most important first
         */
        fun shown(
            chosen: AppLanguage?,
            phone: List<Locale>,
        ): Locale = chosen?.locale ?: phone.firstOrNull { of(it) != null } ?: ENGLISH.locale
    }
}
