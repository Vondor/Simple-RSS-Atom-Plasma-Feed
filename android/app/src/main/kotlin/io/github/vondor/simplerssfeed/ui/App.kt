// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.language.AppLanguage

/**
 * Shows the page that is open.
 *
 * @param choose keeps the chosen language, null for the phone's, and shows the app in it
 * @param leave ends the app, for going back from the only page
 */
@Composable
internal fun App(
    parts: AppParts,
    pages: Pages,
    save: (widgetId: Int, settings: WidgetSettings) -> Unit,
    choose: (AppLanguage?) -> Unit,
    leave: () -> Unit,
) = AppTheme {
    val resumes = resumeCount()
    LaunchedEffect(resumes) {
        // The widget may have been removed from the home screen in the meantime.
        val widgetId = pages.current.page.widgetId
        if (widgetId != 0 && widgetId !in parts.widgets.ids()) pages.startWith(Page(Screen.START))
    }
    val back = { if (pages.canGoBack) pages.back() else leave() }
    BackHandler(enabled = pages.canGoBack, onBack = back)

    // Keeps what was typed and the place in a page while another one lies over it.
    val states = rememberSaveableStateHolder()
    val (page, key) = pages.current
    LaunchedEffect(key) { pages.takeClosed().forEach(states::removeState) }
    key(key) {
        states.SaveableStateProvider(key) {
            when (page.screen) {
                Screen.START -> {
                    StartScreen(parts, onOpen = pages::open)
                }

                Screen.LIST -> {
                    ListScreen(parts, page.widgetId, page.search, onBack = back) {
                        pages.open(Page(Screen.SETTINGS, page.widgetId))
                    }
                }

                Screen.SETTINGS -> {
                    SettingsScreen(parts, page.widgetId, onBack = back, save = save)
                }

                Screen.LANGUAGE -> {
                    LanguageScreen(onBack = back, onChoose = choose)
                }

                Screen.ABOUT -> {
                    AboutScreen(onBack = back, onOpen = pages::open)
                }

                Screen.LICENCE -> {
                    LicenceScreen(onBack = back)
                }

                Screen.PRIVACY -> {
                    PrivacyScreen(onBack = back)
                }

                Screen.LIBRARIES -> {
                    LibrariesScreen(onBack = back)
                }

                Screen.REFRESH_LOG -> {
                    RefreshLogScreen(onBack = back)
                }
            }
        }
    }
}
