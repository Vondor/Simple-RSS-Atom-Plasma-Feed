// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.model

/** What the user set for one home screen widget. A new one starts like the Plasma widget. */
data class WidgetSettings(
    val title: String = "",
    val refreshMinutes: Int = 15,
    val feeds: List<String> = listOf("https://kde.org/announcements/index.xml"),
    val hiddenPatterns: List<String> = emptyList(),
) {
    /** The addresses to load: each once, empty ones left out. */
    val feedsToLoad: List<String> get() = feeds.filter { it.isNotBlank() }.distinct()

    companion object {
        /** Android starts work in the background at most every 15 minutes; 1440 is the widget's own limit. */
        val REFRESH_MINUTES = 15..1440
    }
}
