// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import io.github.vondor.simplerssfeed.language.AppLanguage
import io.github.vondor.simplerssfeed.language.Languages
import io.github.vondor.simplerssfeed.ui.OpenedApp
import java.util.Locale

/** The languages of the phone and of the app, for tests. */
internal object PhoneLanguage {
    private val ofPhone = Languages.ofPhone
    private val context: Context get() = OpenedApp.targetContext.applicationContext

    /**
     * The app thinks that the phone has these languages; a test cannot change them on every Android version.
     * What is open then does not notice, unlike with a real change.
     */
    fun pretend(vararg tags: String) {
        val locales = tags.map(Locale::forLanguageTag)
        Languages.ofPhone = { locales }
    }

    /** Back to "Same as phone" with the phone's real language, whatever a test before has left. */
    fun reset() {
        Languages.ofPhone = ofPhone
        val isChosen =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                !context.getSystemService(LocaleManager::class.java).applicationLocales.isEmpty
            } else {
                Languages.chosen(context) != null
            }
        if (isChosen) Languages.choose(context, null)
        // From Android 13 on Android tells the running app a moment later.
        val phone = ofPhone(context).first().language
        val end = SystemClock.uptimeMillis() + WAIT_MS
        while (context.resources.configuration.locales[0]
                .language != phone
        ) {
            check(SystemClock.uptimeMillis() < end) { "the app did not return to the phone's language, $phone" }
            SystemClock.sleep(50)
        }
    }

    /** The texts of a language, read past the app's own choice. */
    fun texts(language: AppLanguage): Context =
        context.createConfigurationContext(Configuration().apply { setLocales(LocaleList(language.locale)) })

    private const val WAIT_MS = 20_000L
}
