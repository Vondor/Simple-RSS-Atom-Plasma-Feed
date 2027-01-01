// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.vondor.simplerssfeed.PhoneLanguage
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.core.refresh.WidgetState
import io.github.vondor.simplerssfeed.language.AppLanguage
import io.github.vondor.simplerssfeed.language.Languages
import io.github.vondor.simplerssfeed.ui.OpenedApp
import io.github.vondor.simplerssfeed.ui.ShownTimes
import io.github.vondor.simplerssfeed.widget.TestHomeScreen.HostView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The home screen widget in each language, which Android itself never gives to a widget. */
@RunWith(AndroidJUnit4::class)
class WidgetLanguageTest {
    private val context: Context = OpenedApp.targetContext
    private lateinit var home: TestHomeScreen

    @Before
    fun start() {
        home = TestHomeScreen()
        home.showWallpaper()
    }

    @After
    fun stop() {
        try {
            home.close()
        } finally {
            WidgetArticles.source = WidgetArticles.stored
            PhoneLanguage.reset()
        }
    }

    /** What a widget with four feeds shows after a refresh in which [count] of them failed. */
    private fun fail(count: Int) {
        val news = OpenedApp.morningNews()
        val urls = news.keys.toList()
        val failed = urls.takeLast(count).associateWith { FeedResult.Failed(LoadFailure.NoAnswer) }
        val state = WidgetState().after(urls, news, 1).after(urls, news + failed, System.currentTimeMillis())
        val content = WidgetContent.of(WidgetSettings("Morning news", feeds = urls), state)
        WidgetArticles.source = ArticleSource { _, _ -> content }
    }

    private fun waitForFailedLine(
        widget: HostView,
        line: String,
    ) = home.waitFor("\"$line\"", widget) { widget.text(R.id.widget_failed_line) == line }

    private fun description(
        widget: HostView,
        id: Int,
    ) = home.onMain { widget.findViewById<View>(id).contentDescription }

    @Test
    fun eachLanguageAndBackToThePhones() {
        fail(1)
        val widget = home.addWidget()
        waitForFailedLine(widget, "1 of 4 feeds could not be loaded.")
        (AppLanguage.entries + null).forEach { language ->
            Languages.choose(context, language)
            listOf(2, 1).forEach { count ->
                fail(count)
                RssWidget.showAll(context)
                val texts = PhoneLanguage.texts(language ?: AppLanguage.ENGLISH)
                waitForFailedLine(widget, texts.resources.getQuantityString(R.plurals.app_failed, count, count, 4))
                assertEquals(texts.getString(R.string.app_search), home.onMain { widget.text(R.id.widget_search) })
                val updated = checkNotNull(WidgetArticles.source.load(context, 0).lastUpdated)
                val time = ShownTimes(context).updated(updated)
                assertEquals(
                    texts.getString(R.string.app_last_updated, time),
                    home.onMain { widget.text(R.id.widget_updated) },
                )
                assertEquals(texts.getString(R.string.app_refresh), description(widget, R.id.widget_refresh))
                assertEquals(texts.getString(R.string.app_refreshing), description(widget, R.id.widget_refreshing))
                assertEquals(texts.getString(R.string.app_settings), description(widget, R.id.widget_settings))
            }
            home.checkControls(widget)
            home.checkNothingIsCutOff(widget)
            home.screenshot("widget-language-${language?.tag ?: "phone"}")
        }
    }

    /** Written out, so that a mistake in the translations themselves shows, too. */
    @Test
    fun oneAndTwoFailedFeedsReadRight() {
        fail(1)
        val widget = home.addWidget()
        mapOf(
            AppLanguage.ENGLISH to
                listOf("1 of 4 feeds could not be loaded.", "2 of 4 feeds could not be loaded."),
            AppLanguage.GERMAN to
                listOf("1 von 4 Feeds konnte nicht geladen werden.", "2 von 4 Feeds konnten nicht geladen werden."),
            AppLanguage.KLINGON to
                listOf("4 mungmey: 1 lI'laHbe'lu'.", "4 mungmey: 2 lI'laHbe'lu'."),
            // Android knows no singular in Quenya.
            AppLanguage.QUENYA to
                listOf("1 ho 4 ehteler uar polir cólienna.", "2 ho 4 ehteler uar polir cólienna."),
        ).forEach { (language, lines) ->
            Languages.choose(context, language)
            lines.forEachIndexed { index, line ->
                fail(index + 1)
                RssWidget.showAll(context)
                waitForFailedLine(widget, line)
            }
        }
    }

    @Test
    fun aPhoneInAnUnknownLanguageShowsEnglish() {
        fail(1)
        PhoneLanguage.pretend("de-DE")
        val widget = home.addWidget()
        waitForFailedLine(widget, "1 von 4 Feeds konnte nicht geladen werden.")
        PhoneLanguage.pretend("fr-FR")
        RssWidget.showAll(context)
        waitForFailedLine(widget, "1 of 4 feeds could not be loaded.")
    }

    /** The choice in the phone's settings: Android tells the app, and nobody opens it. */
    @Test
    fun aChoiceInThePhonesSettingsReachesTheWidget() {
        assumeTrue("Android has this choice since version 13", Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
        fail(1)
        val widget = home.addWidget()
        waitForFailedLine(widget, "1 of 4 feeds could not be loaded.")
        OpenedApp.shell("cmd locale set-app-locales ${context.packageName} --user 0 --locales de-DE")
        waitForFailedLine(widget, "1 von 4 Feeds konnte nicht geladen werden.")
        assertEquals(AppLanguage.GERMAN, Languages.chosen(context))
        OpenedApp.shell("cmd locale set-app-locales ${context.packageName} --user 0")
        waitForFailedLine(widget, "1 of 4 feeds could not be loaded.")
    }

    /** The same way Android tells of another language of the phone, on every version. */
    @Test
    fun androidTellsTheWidgetAboutAnotherLanguage() {
        val change = Intent(Intent.ACTION_LOCALE_CHANGED).setPackage(context.packageName)
        val receivers = context.packageManager.queryBroadcastReceivers(change, 0).map { it.activityInfo.name }
        assertEquals(listOf(RssWidget::class.java.name), receivers.filter { "simplerssfeed" in it })
    }

    @Test
    fun theWindowWithTheReasonsHasTheLanguageToo() {
        fail(1)
        Languages.choose(context, AppLanguage.GERMAN)
        val widget = home.addWidget()
        waitForFailedLine(widget, "1 von 4 Feeds konnte nicht geladen werden.")
        val window = home.open(FailuresActivity::class.java, home.onMain { widget.findViewById(R.id.widget_failed) })
        home.waitForText("https://example.org/feed: keine Antwort innerhalb von 15 Sekunden")
        home.waitForText("Schließen")
        home.onMain { window.finish() }
    }

    /** They are stored in the language of their refresh. */
    @Test
    fun articlesWithoutATitleChangeTheirLanguage() {
        WidgetArticles.source = TestArticles.source("", listOf(TestArticles.list(1)[0].copy(title = "No Title")))
        val widget = home.addWidget()
        val title = {
            widget
                .shownRows()
                .firstOrNull()
                ?.findViewById<TextView>(R.id.article_title)
                ?.text
                ?.toString()
        }
        home.waitFor("English row", widget) { title() == "No Title" }
        Languages.choose(context, AppLanguage.GERMAN)
        RssWidget.showAll(context)
        home.waitFor("German row", widget) { title() == "Ohne Titel" }
    }

    /** What the phone's list of widgets gets from Android 15 on. */
    @Test
    fun theExampleHasTheLanguage() {
        Languages.choose(context, AppLanguage.GERMAN)
        val example =
            home.onMain { WidgetPreview.views(context).apply(context, FrameLayout(context)) }
        val search = example.findViewById<TextView>(R.id.preview_search)
        assertEquals("Artikel suchen …", search.text.toString())
        home.showAlone(example, 320, 400)
        home.screenshot("widget-preview-example-de")
    }
}
