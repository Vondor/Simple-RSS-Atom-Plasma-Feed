// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.runtime.saveable.Saver
import io.github.vondor.simplerssfeed.core.input.hiddenPattern
import io.github.vondor.simplerssfeed.core.input.normalizeFeedUrl
import io.github.vondor.simplerssfeed.core.model.WidgetSettings

/**
 * The settings page as it stands, with the rules of the Plasma widget's page
 * (contents/ui/configGeneral.qml).
 *
 * @property minutesTyped the interval as typed, also empty or out of range
 * @property minutes the interval before, for a field that is left empty
 * @property newFeed typed below the feeds and not added yet
 * @property newPattern typed below the hidden words and not added yet
 */
internal data class SettingsDraft(
    val title: String,
    val minutesTyped: String,
    val minutes: Int,
    val feeds: List<String>,
    val hiddenPatterns: List<String>,
    val showSearch: Boolean = true,
    val newFeed: String = "",
    val newPattern: String = "",
) {
    constructor(settings: WidgetSettings) : this(
        settings.title,
        settings.refreshMinutes.toString(),
        settings.refreshMinutes,
        settings.feeds,
        settings.hiddenPatterns,
        settings.showSearch,
    )

    /** What "Add" would add, or null when it is no web address. */
    private val newFeedUrl: String? get() = normalizeFeedUrl(newFeed)

    val newFeedIsKnown: Boolean get() = newFeedUrl in feeds
    val newFeedIsWrong: Boolean get() = newFeed.isNotBlank() && newFeedUrl == null

    fun withMinutes(typed: String): SettingsDraft {
        val digits = typed.filter { it.isDigit() }.take(MAX_DIGITS)
        return copy(minutesTyped = digits)
    }

    /** The interval within its limits, for when typing it has ended. */
    fun withMinutesInRange(): SettingsDraft {
        val inRange = (minutesTyped.toIntOrNull() ?: minutes).coerceIn(WidgetSettings.REFRESH_MINUTES)
        return copy(minutesTyped = inRange.toString(), minutes = inRange)
    }

    fun withMinutesChanged(by: Int): SettingsDraft =
        withMinutesInRange().let { it.withMinutes((it.minutes + by).coerceAtLeast(0).toString()).withMinutesInRange() }

    /** Without a change when the address is wrong; a known one only empties the field. */
    fun withNewFeedAdded(): SettingsDraft {
        val url = newFeedUrl ?: return this
        return copy(feeds = if (url in feeds) feeds else feeds + url, newFeed = "")
    }

    /** Any text can be a hidden word, see [hiddenPattern]. */
    fun withNewPatternAdded(): SettingsDraft {
        if (newPattern.isBlank()) return copy(newPattern = "")
        val pattern = hiddenPattern(newPattern)
        val patterns = if (pattern in hiddenPatterns) hiddenPatterns else hiddenPatterns + pattern
        return copy(hiddenPatterns = patterns, newPattern = "")
    }

    /** What to store when the page is left: what was typed and is valid counts as added. */
    fun toSettings(): WidgetSettings =
        withMinutesInRange().withNewFeedAdded().withNewPatternAdded().let {
            WidgetSettings(it.title, it.minutes, it.feeds, it.hiddenPatterns, it.showSearch)
        }

    companion object {
        // One more than needed, so that 9999 is seen to become 1440.
        private const val MAX_DIGITS = 5

        /** Keeps the page through a turn of the phone and through Android ending the app. */
        val Saver =
            Saver<SettingsDraft?, ArrayList<Any>>(
                save = { draft ->
                    draft?.run {
                        arrayListOf(
                            title,
                            minutesTyped,
                            minutes,
                            ArrayList(feeds),
                            ArrayList(hiddenPatterns),
                            showSearch,
                            newFeed,
                            newPattern,
                        )
                    }
                },
                restore = { saved ->
                    SettingsDraft(
                        title = saved[0] as String,
                        minutesTyped = saved[1] as String,
                        minutes = saved[2] as Int,
                        feeds = (saved[3] as List<*>).filterIsInstance<String>(),
                        hiddenPatterns = (saved[4] as List<*>).filterIsInstance<String>(),
                        showSearch = saved[5] as Boolean,
                        newFeed = saved[6] as String,
                        newPattern = saved[7] as String,
                    )
                },
            )
    }
}
