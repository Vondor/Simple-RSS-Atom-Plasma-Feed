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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
        Announced {
            if (unreadable) {
                Text(stringResource(R.string.app_storage_problem), Modifier.padding(SIDE), style = Styles.normal)
            }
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
                .wider()
                .toggleable(on, role = Role.Switch, onValueChange = onChange)
                .heightIn(min = TOUCH)
                .padding(horizontal = BEYOND),
    ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(stringResource(R.string.app_show_search), style = Styles.label)
            SmallText(stringResource(R.string.app_show_search_hint))
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

/** Side by side; with large text the buttons go below the field, which would be too narrow beside them. */
@Composable
private fun FieldAndButtons(
    modifier: Modifier = Modifier,
    field: @Composable (Modifier) -> Unit,
    buttons: @Composable () -> Unit,
) {
    val gap = Arrangement.spacedBy(8.dp)
    if (isTextLarge()) {
        Column(verticalArrangement = gap, horizontalAlignment = Alignment.End, modifier = modifier) {
            field(Modifier.fillMaxWidth())
            Row(horizontalArrangement = gap) { buttons() }
        }
    } else {
        Row(horizontalArrangement = gap, verticalAlignment = Alignment.Bottom, modifier = modifier) {
            field(Modifier.weight(1f))
            buttons()
        }
    }
}

@Composable
private fun Interval(
    draft: SettingsDraft,
    change: ((SettingsDraft) -> SettingsDraft) -> Unit,
) {
    val focus = LocalFocusManager.current
    val unit = pluralStringResource(R.plurals.app_minutes, draft.minutesTyped.toIntOrNull() ?: draft.minutes)
    val state = "${draft.minutesTyped} $unit"
    FieldAndButtons(
        modifier = Modifier.padding(top = 12.dp),
        field = { modifier ->
            Field(
                value = draft.minutesTyped,
                onValueChange = { typed -> change { it.withMinutes(typed) } },
                label = stringResource(R.string.app_interval),
                unit = unit,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
                modifier =
                    modifier.onFocusChanged { state ->
                        if (!state.isFocused) change { it.withMinutesInRange() }
                    },
            )
        },
    ) {
        StepButton(Icons.Less, stringResource(R.string.app_interval_less), state) {
            change { it.withMinutesChanged(-1) }
        }
        StepButton(Icons.More, stringResource(R.string.app_interval_more), state) {
            change { it.withMinutesChanged(1) }
        }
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

/**
 * One step for a tap, and more while the button is held.
 *
 * @param state the number now, which a screen reader says after each step
 */
@Composable
private fun StepButton(
    icon: ImageVector,
    name: String,
    state: String,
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
                    .clickable(
                        interactions,
                        ripple(focusRingShape = CORNER),
                        role = Role.Button,
                    ) { if (!repeated) step() }
                    .semantics { stateDescription = state },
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
    var editChecked by rememberSaveable { mutableStateOf(false) }
    val add = {
        checked = true
        change { it.withNewFeedAdded() }
    }
    ListLabel(stringResource(R.string.app_feeds))
    Entries(
        draft.feeds,
        empty = stringResource(R.string.app_no_feeds),
        remove = stringResource(R.string.app_remove_feed),
        onRemove = { index -> change { it.withoutFeed(index) } },
        edit = draft.feedEdit,
        onEdit = { index ->
            editChecked = false
            change { it.withFeedEditAt(index) }
        },
    ) { edit ->
        EditRow(
            value = edit.text,
            onValueChange = { typed ->
                editChecked = false
                change { it.copy(feedEdit = it.feedEdit?.copy(text = typed)) }
            },
            keyboardType = KeyboardType.Uri,
            onDone = {
                editChecked = true
                change { it.withFeedEditDone() }
            },
            onCancel = { change { it.copy(feedEdit = null) } },
            onLeft = { editChecked = true },
            problem =
                when {
                    draft.editedFeedIsKnown -> stringResource(R.string.app_feed_known)
                    editChecked && draft.editedFeedIsWrong -> stringResource(R.string.app_feed_wrong)
                    else -> null
                },
        )
    }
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
        problem =
            when {
                draft.newFeedIsKnown -> stringResource(R.string.app_feed_known)
                checked && draft.newFeedIsWrong -> stringResource(R.string.app_feed_wrong)
                else -> null
            },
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
        onRemove = { index -> change { it.withoutPattern(index) } },
        edit = draft.patternEdit,
        onEdit = { index -> change { it.withPatternEditAt(index) } },
    ) { edit ->
        EditRow(
            value = edit.text,
            onValueChange = { typed -> change { it.copy(patternEdit = it.patternEdit?.copy(text = typed)) } },
            keyboardType = KeyboardType.Text,
            onDone = { change { it.withPatternEditDone() } },
            onCancel = { change { it.copy(patternEdit = null) } },
            problem = if (draft.editedPatternIsKnown) stringResource(R.string.app_pattern_known) else null,
        )
    }
    AddRow(
        value = draft.newPattern,
        onValueChange = { typed -> change { it.copy(newPattern = typed) } },
        placeholder = stringResource(R.string.app_new_pattern),
        keyboardType = KeyboardType.Text,
        onAdd = { change { it.withNewPatternAdded() } },
    )
    SmallText(
        stringResource(R.string.app_hidden_hint),
        Modifier.wider().reachable().padding(horizontal = BEYOND),
    )
}

@Composable
private fun ListLabel(text: String) =
    Text(text, style = Styles.label, modifier = Modifier.padding(top = 12.dp).semantics { heading() })

/**
 * @param remove the button's name; a screen reader also says what it removes
 * @param edit the entry that is being changed, if any
 * @param editor takes the place of that entry
 */
@Composable
private fun Entries(
    entries: List<String>,
    empty: String,
    remove: String,
    onRemove: (index: Int) -> Unit,
    edit: EntryEdit?,
    onEdit: (index: Int) -> Unit,
    editor: @Composable (EntryEdit) -> Unit,
) {
    val change = stringResource(R.string.app_edit)
    Framed(modifier = Modifier.fillMaxWidth(), strong = true) {
        Column(modifier = Modifier.fillMaxWidth()) {
            entries.forEachIndexed { index, entry ->
                if (index == edit?.index) {
                    editor(edit)
                    return@forEachIndexed
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.heightIn(min = TOUCH).padding(start = 12.dp),
                ) {
                    Text(
                        entry,
                        style = Styles.small,
                        modifier = Modifier.weight(1f).padding(vertical = 6.dp),
                    )
                    IconAction(Icons.Edit, "$change: $entry", { onEdit(index) }, quiet = true)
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

/** The entry as a field, with its buttons below: beside it, an address would have too little room. */
@Composable
private fun EditRow(
    value: String,
    onValueChange: (String) -> Unit,
    keyboardType: KeyboardType,
    onDone: () -> Unit,
    onCancel: () -> Unit,
    onLeft: () -> Unit = {},
    problem: String?,
) {
    val focus = remember { FocusRequester() }
    // Once: after a turn of the phone the focus is where the user had it.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!opened) focus.requestFocus()
        opened = true
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.End,
        modifier = Modifier.padding(8.dp),
    ) {
        EntryField(
            value,
            onValueChange,
            stringResource(R.string.app_edit),
            keyboardType,
            onDone,
            onLeft,
            Modifier.fillMaxWidth().focusRequester(focus),
        )
        Problem(problem, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            WordButton(stringResource(R.string.app_cancel), enabled = true, onCancel)
            WordButton(stringResource(R.string.app_ok), enabled = value.isNotBlank(), onDone)
        }
    }
}

/**
 * For an address or a pattern.
 *
 * @param onLeft the user went on to something else
 */
@Composable
private fun EntryField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    onDone: () -> Unit,
    onLeft: () -> Unit,
    modifier: Modifier,
) {
    var focused by remember { mutableStateOf(false) }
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
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier =
            modifier.onFocusChanged { state ->
                if (focused && !state.isFocused) onLeft()
                focused = state.isFocused
            },
    )
}

/** @param text why the typed text cannot be taken, or null */
@Composable
private fun Problem(
    text: String?,
    modifier: Modifier = Modifier,
) = Announced {
    if (text != null) {
        Text(text, style = Styles.small, color = MaterialTheme.colorScheme.error, modifier = modifier)
    }
}

/**
 * @param onLeft the user went on without adding the text
 * @param problem why the text cannot be added
 */
@Composable
private fun AddRow(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    keyboardType: KeyboardType,
    onAdd: () -> Unit,
    onLeft: () -> Unit = {},
    problem: String? = null,
) {
    Column {
        FieldAndButtons(
            field = { modifier ->
                EntryField(value, onValueChange, placeholder, keyboardType, onAdd, onLeft, modifier)
            },
        ) { WordButton(stringResource(R.string.app_add), enabled = value.isNotBlank(), onAdd) }
        Problem(problem, Modifier.padding(top = 5.dp))
    }
}

@Composable
internal fun WordButton(
    word: String,
    enabled: Boolean,
    onClick: () -> Unit,
) = Framed {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .clickable(null, ripple(focusRingShape = CORNER), enabled, role = Role.Button, onClick = onClick)
                .heightIn(min = TOUCH)
                .widthIn(min = TOUCH)
                .padding(horizontal = 16.dp),
    ) {
        Text(
            word,
            style = Styles.label,
            color = LocalContentColor.current.copy(alpha = if (enabled) 1f else 0.5f),
        )
    }
}
