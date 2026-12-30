// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.runtime.saveable.Saver
import io.github.vondor.simplerssfeed.core.input.hiddenPattern
import io.github.vondor.simplerssfeed.core.input.normalizeFeedUrl
import io.github.vondor.simplerssfeed.core.model.WidgetSettings

/** An entry of a list while it is changed: its place in the list and the text so far. */
internal data class EntryEdit(
    val index: Int,
    val text: String,
)

/**
 * The settings page as it stands, with the rules of the Plasma widget's page
 * (contents/ui/configGeneral.qml).
 *
 * @property minutesTyped the interval as typed, also empty or out of range
 * @property minutes the interval before, for a field that is left empty
 * @property newFeed typed below the feeds and not added yet
 * @property newPattern typed below the hidden words and not added yet
 * @property feedEdit the feed that is being changed, if any
 * @property patternEdit the hidden word that is being changed, if any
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
    val feedEdit: EntryEdit? = null,
    val patternEdit: EntryEdit? = null,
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

    /** Whether the changed address is the one of another entry. */
    val editedFeedIsKnown: Boolean
        get() = feedEdit?.let { normalizeFeedUrl(it.text) in feeds.without(it.index) } ?: false
    val editedFeedIsWrong: Boolean get() = feedEdit != null && normalizeFeedUrl(feedEdit.text) == null
    val editedPatternIsKnown: Boolean
        get() = patternEdit?.let { hiddenPattern(it.text) in hiddenPatterns.without(it.index) } ?: false

    /** Opens a feed for changing. A change still open elsewhere is kept if it can be. */
    fun withFeedEditAt(index: Int): SettingsDraft =
        withFeedEditDone().let { it.copy(feedEdit = EntryEdit(index, it.feeds[index])) }

    fun withPatternEditAt(index: Int): SettingsDraft =
        withPatternEditDone().let { it.copy(patternEdit = EntryEdit(index, it.hiddenPatterns[index])) }

    /** Puts the changed address in its place. Stays open when it is wrong or already in the list. */
    fun withFeedEditDone(): SettingsDraft {
        val edit = feedEdit ?: return this
        if (edit.text == feeds[edit.index]) return copy(feedEdit = null)
        val url = normalizeFeedUrl(edit.text)
        if (url == null || editedFeedIsKnown) return this
        return copy(feeds = feeds.with(edit.index, url), feedEdit = null)
    }

    /** As [withFeedEditDone]; only an empty or a known word stays open. */
    fun withPatternEditDone(): SettingsDraft {
        val edit = patternEdit ?: return this
        if (edit.text == hiddenPatterns[edit.index]) return copy(patternEdit = null)
        if (edit.text.isBlank() || editedPatternIsKnown) return this
        return copy(hiddenPatterns = hiddenPatterns.with(edit.index, hiddenPattern(edit.text)), patternEdit = null)
    }

    fun withoutFeed(index: Int): SettingsDraft =
        copy(feeds = feeds.without(index), feedEdit = feedEdit.afterRemoving(index))

    fun withoutPattern(index: Int): SettingsDraft =
        copy(hiddenPatterns = hiddenPatterns.without(index), patternEdit = patternEdit.afterRemoving(index))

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

    /**
     * What to store when the page is left: what was typed and is valid counts as
     * added or changed. An entry changed into something invalid stays as it was.
     */
    fun toSettings(): WidgetSettings =
        withMinutesInRange()
            .withFeedEditDone()
            .withPatternEditDone()
            .withNewFeedAdded()
            .withNewPatternAdded()
            .let {
                WidgetSettings(it.title, it.minutes, it.feeds, it.hiddenPatterns, it.showSearch)
            }

    companion object {
        // One more than needed, so that 9999 is seen to become 1440.
        private const val MAX_DIGITS = 5
        private const val NO_EDIT = -1

        private fun editFrom(
            index: Any,
            text: Any,
        ) = if (index == NO_EDIT) null else EntryEdit(index as Int, text as String)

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
                            feedEdit?.index ?: NO_EDIT,
                            feedEdit?.text.orEmpty(),
                            patternEdit?.index ?: NO_EDIT,
                            patternEdit?.text.orEmpty(),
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
                        feedEdit = editFrom(saved[8], saved[9]),
                        patternEdit = editFrom(saved[10], saved[11]),
                    )
                },
            )
    }
}

private fun List<String>.without(index: Int) = filterIndexed { at, _ -> at != index }

private fun List<String>.with(
    index: Int,
    entry: String,
) = mapIndexed { at, old -> if (at == index) entry else old }

private fun EntryEdit?.afterRemoving(index: Int): EntryEdit? =
    when {
        this == null || this.index == index -> null
        this.index > index -> copy(index = this.index - 1)
        else -> this
    }
