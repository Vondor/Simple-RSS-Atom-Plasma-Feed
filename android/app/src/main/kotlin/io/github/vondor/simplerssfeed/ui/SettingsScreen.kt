// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import kotlinx.coroutines.delay

// Holding a button: how long until it repeats, and how long between two steps.
private const val HOLD_MS = 500L
private const val REPEAT_MS = 50L

/**
 * The settings of one widget. There is no "Save": [save] gets what the page
 * holds each time it goes away, by going back as well as by leaving the app.
 */
@Composable
internal fun SettingsScreen(
    parts: AppParts,
    widgetId: Int,
    onBack: () -> Unit,
    save: (widgetId: Int, settings: WidgetSettings) -> Unit,
) {
    var draft by rememberSaveable(stateSaver = SettingsDraft.Saver) { mutableStateOf(null) }
    var unreadable by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (draft == null) {
            draft = orNullOnFullPhone { SettingsDraft(parts.store.settings(widgetId)) }
            unreadable = draft == null
        }
    }
    LifecycleStartEffect(widgetId) {
        onStopOrDispose { draft?.let { save(widgetId, it.toSettings()) } }
    }

    PageFrame(title = stringResource(R.string.app_settings), onBack = onBack) {
        if (unreadable) {
            Text(stringResource(R.string.app_storage_problem), Modifier.padding(SIDE), style = Styles.normal)
        }
        draft?.let { current -> SettingsPage(current) { change -> draft = draft?.let(change) } }
    }
}

@Composable
private fun SettingsPage(
    draft: SettingsDraft,
    change: ((SettingsDraft) -> SettingsDraft) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = SIDE).padding(bottom = 24.dp),
    ) {
        Field(
            value = draft.title,
            onValueChange = { typed -> change { it.copy(title = typed) } },
            label = stringResource(R.string.app_widget_title),
            placeholder = stringResource(R.string.app_widget_title_empty),
            keyboardOptions =
                KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            modifier = Modifier.padding(top = 12.dp),
        )
        SearchSwitch(draft.showSearch) { on -> change { it.copy(showSearch = on) } }
        Interval(draft, change)
        Feeds(draft, change)
        HiddenWords(draft, change)
    }
}

/** The whole line is the switch, so a tap on its text counts, too. */
@Composable
private fun SearchSwitch(
    on: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .padding(top = 8.dp)
                .fillMaxWidth()
                .toggleable(on, role = Role.Switch, onValueChange = onChange)
                .heightIn(min = TOUCH),
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(stringResource(R.string.app_show_search), style = Styles.label)
            SmallText(stringResource(R.string.app_show_search_hint))
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun Interval(
    draft: SettingsDraft,
    change: ((SettingsDraft) -> SettingsDraft) -> Unit,
) {
    val focus = LocalFocusManager.current
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
        modifier = Modifier.padding(top = 12.dp),
    ) {
        Field(
            value = draft.minutesTyped,
            onValueChange = { typed -> change { it.withMinutes(typed) } },
            label = stringResource(R.string.app_interval),
            unit = pluralStringResource(R.plurals.app_minutes, draft.minutesTyped.toIntOrNull() ?: draft.minutes),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            modifier =
                Modifier.weight(1f).onFocusChanged { state ->
                    if (!state.isFocused) change { it.withMinutesInRange() }
                },
        )
        StepButton(Icons.Less, stringResource(R.string.app_interval_less)) { change { it.withMinutesChanged(-1) } }
        StepButton(Icons.More, stringResource(R.string.app_interval_more)) { change { it.withMinutesChanged(1) } }
    }
    SmallText(
        pluralStringResource(
            R.plurals.app_interval_hint,
            WidgetSettings.REFRESH_MINUTES.last,
            WidgetSettings.REFRESH_MINUTES.first,
            WidgetSettings.REFRESH_MINUTES.last,
        ),
    )
}

/** One step for a tap, and more while the button is held. */
@Composable
private fun StepButton(
    icon: ImageVector,
    name: String,
    onStep: () -> Unit,
) {
    val step by rememberUpdatedState(onStep)
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var repeated by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) {
        repeated = false
        if (!pressed) return@LaunchedEffect
        delay(HOLD_MS)
        repeated = true
        while (true) {
            step()
            delay(REPEAT_MS)
        }
    }
    Framed {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier
                    .size(TOUCH)
                    // The end of a long press is no step of its own.
                    .clickable(interactions, ripple(), role = Role.Button) { if (!repeated) step() },
        ) { Icon(icon, contentDescription = name, modifier = Modifier.size(18.dp)) }
    }
}

@Composable
private fun Feeds(
    draft: SettingsDraft,
    change: ((SettingsDraft) -> SettingsDraft) -> Unit,
) {
    // Not while the address is still being typed.
    var checked by rememberSaveable { mutableStateOf(false) }
    val add = {
        checked = true
        change { it.withNewFeedAdded() }
    }
    ListLabel(stringResource(R.string.app_feeds))
    Entries(
        draft.feeds,
        empty = stringResource(R.string.app_no_feeds),
        remove = stringResource(R.string.app_remove_feed),
    ) { index -> change { it.copy(feeds = it.feeds.without(index)) } }
    AddRow(
        value = draft.newFeed,
        onValueChange = { typed ->
            checked = false
            change { it.copy(newFeed = typed) }
        },
        placeholder = stringResource(R.string.app_new_feed),
        keyboardType = KeyboardType.Uri,
        onAdd = add,
        onLeft = { checked = true },
    )
    val hint =
        when {
            draft.newFeedIsKnown -> R.string.app_feed_known
            checked && draft.newFeedIsWrong -> R.string.app_feed_wrong
            else -> return
        }
    Text(
        stringResource(hint),
        style = Styles.small,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun HiddenWords(
    draft: SettingsDraft,
    change: ((SettingsDraft) -> SettingsDraft) -> Unit,
) {
    ListLabel(stringResource(R.string.app_hidden))
    Entries(
        draft.hiddenPatterns,
        empty = stringResource(R.string.app_nothing_hidden),
        remove = stringResource(R.string.app_remove_pattern),
    ) { index -> change { it.copy(hiddenPatterns = it.hiddenPatterns.without(index)) } }
    AddRow(
        value = draft.newPattern,
        onValueChange = { typed -> change { it.copy(newPattern = typed) } },
        placeholder = stringResource(R.string.app_new_pattern),
        keyboardType = KeyboardType.Text,
        onAdd = { change { it.withNewPatternAdded() } },
    )
    SmallText(stringResource(R.string.app_hidden_hint))
}

private fun List<String>.without(index: Int) = filterIndexed { at, _ -> at != index }

@Composable
private fun ListLabel(text: String) =
    Text(text, style = Styles.label, modifier = Modifier.padding(top = 12.dp).semantics { heading() })

/** @param remove the button's name; a screen reader also says what it removes */
@Composable
private fun Entries(
    entries: List<String>,
    empty: String,
    remove: String,
    onRemove: (index: Int) -> Unit,
) {
    Framed(modifier = Modifier.fillMaxWidth(), strong = true) {
        Column(modifier = Modifier.fillMaxWidth()) {
            entries.forEachIndexed { index, entry ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.heightIn(min = TOUCH).padding(start = 12.dp),
                ) {
                    Text(
                        entry,
                        style = Styles.small,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                    )
                    IconAction(Icons.Remove, "$remove: $entry", { onRemove(index) }, quiet = true)
                }
            }
            if (entries.isEmpty()) {
                Text(
                    empty,
                    style = Styles.small.copy(fontStyle = FontStyle.Italic),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 15.dp),
                )
            }
        }
    }
}

/** @param onLeft the user went on without adding the text */
@Composable
private fun AddRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    onAdd: () -> Unit,
    onLeft: () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(
            value = value,
            onValueChange = onValueChange,
            placeholder = placeholder,
            keyboardOptions =
                KeyboardOptions(
                    // A keyboard must not "correct" an address or a pattern.
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    keyboardType = keyboardType,
                    imeAction = ImeAction.Done,
                ),
            keyboardActions = KeyboardActions(onDone = { onAdd() }),
            modifier =
                Modifier.weight(1f).onFocusChanged { state ->
                    if (focused && !state.isFocused) onLeft()
                    focused = state.isFocused
                },
        )
        val enabled = value.isNotBlank()
        Framed {
            Box(
                contentAlignment = Alignment.Center,
                modifier =
                    Modifier
                        .clickable(enabled = enabled, role = Role.Button, onClick = onAdd)
                        .heightIn(min = TOUCH)
                        .widthIn(min = TOUCH)
                        .padding(horizontal = 16.dp),
            ) {
                Text(
                    stringResource(R.string.app_add),
                    style = Styles.label,
                    color = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.5f),
                )
            }
        }
    }
}
