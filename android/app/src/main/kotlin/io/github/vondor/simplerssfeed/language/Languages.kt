// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.language

import android.app.LocaleManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.view.ContextThemeWrapper
import androidx.annotation.RequiresApi
import androidx.core.content.edit
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import java.util.Locale

/**
 * The chosen language and the texts in it. From Android 13 on Android keeps
 * the choice, so it also stands in the phone's settings; before, the app does.
 *
 * Android applies its own choice to the app late, and never to a widget. So
 * every text comes from a context made here, on all versions: a window calls
 * [showIn], everything else uses [texts].
 */
internal object Languages {
    private const val FILE = "language"
    private const val CHOSEN = "chosen"

    /** The phone's languages, the most important first. Only tests put others here. */
    @Volatile
    var ofPhone: (Context) -> List<Locale> = ::phoneLocales

    /** Null for the same as the phone. */
    fun chosen(context: Context): AppLanguage? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AppLanguage.of(manager(context).applicationLocales.toList())
        } else {
            stored(context)
        }

    /**
     * Keeps the choice. The caller shows it: see RssWidget.showAll for the
     * widgets. From Android 13 on Android builds the open windows anew.
     */
    fun choose(
        context: Context,
        language: AppLanguage?,
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager(context).applicationLocales = LocaleList.forLanguageTags(language?.tag.orEmpty())
        } else {
            preferences(context).edit { if (language == null) remove(CHOSEN) else putString(CHOSEN, language.tag) }
        }
    }

    /** After an update of the phone to Android 13 or newer: hands the choice over to Android, once. */
    fun moveToAndroid(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val before = stored(context) ?: return
        if (manager(context).applicationLocales.isEmpty) choose(context, before)
        preferences(context).edit { remove(CHOSEN) }
    }

    /** The language of the texts at this moment. */
    fun shown(context: Context): Locale = AppLanguage.shown(chosen(context), ofPhone(context))

    /** For texts outside a window. Made for each use, as the choice may change at any time. */
    fun texts(context: Context): Context = context.withLocale(shown(context))

    /** For dates and times: they follow the phone's region, whatever language the app has. */
    fun ofRegion(context: Context): Context =
        // Only the first one: of several, Android would prefer one the app has texts for.
        context.withLocale(ofPhone(context).firstOrNull() ?: Locale.getDefault())

    /** Shows a window's texts in the chosen language; for its attachBaseContext, before it reads any. */
    fun ContextThemeWrapper.showIn(base: Context) = applyOverrideConfiguration(only(shown(base)))

    /**
     * Articles without a title are stored with "No Title" in the language of
     * their refresh; this puts in the one shown now.
     */
    fun titlesIn(
        context: Context,
        content: WidgetContent,
    ): WidgetContent {
        val now = texts(context).getString(R.string.no_title)
        val all = AppLanguage.entries.map { context.withLocale(it.locale).getString(R.string.no_title) }.toSet()
        return content.copy(articles = content.articles.map { if (it.title in all) it.copy(title = now) else it })
    }

    private fun Context.withLocale(locale: Locale) = applicationContext.createConfigurationContext(only(locale))

    /** Changes nothing but the language; without the zero it would also undo the phone's text size. */
    private fun only(locale: Locale) =
        Configuration().apply {
            fontScale = 0f
            setLocales(LocaleList(locale))
        }

    private fun phoneLocales(context: Context): List<Locale> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager(context).systemLocales.toList()
        } else {
            Resources
                .getSystem()
                .configuration.locales
                .toList()
        }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun manager(context: Context) = context.getSystemService(LocaleManager::class.java)

    private fun stored(context: Context): AppLanguage? =
        preferences(context).getString(CHOSEN, null)?.let { AppLanguage.of(listOf(Locale.forLanguageTag(it))) }

    private fun preferences(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private fun LocaleList.toList(): List<Locale> = List(size()) { get(it) }
}
