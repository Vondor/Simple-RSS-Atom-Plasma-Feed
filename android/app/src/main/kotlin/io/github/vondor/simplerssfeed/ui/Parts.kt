// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.vondor.simplerssfeed.R
import kotlinx.coroutines.launch

// The pieces the screens are built from, with the sizes of the approved
// pictures. Only what can be touched is larger there, at least 48 dp.

internal val TOUCH = 48.dp
internal val CORNER = RoundedCornerShape(8.dp)

/** From this text size of the phone on, 1 is normal, pages and widgets are arranged for large text. */
internal const val LARGE_TEXT = 1.3f

@Composable
internal fun isTextLarge() = LocalDensity.current.fontScale > LARGE_TEXT

// Below this height a keyboard leaves no room for the title and a field.
private val LOW_WINDOW = 480.dp
private const val TITLE_LINES = 3

/** What stands beside the text of a page. */
internal val SIDE = 18.dp

internal object Styles {
    val pageTitle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold)
    val heading = TextStyle(fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
    val strong = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold)
    val label = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
    val normal = TextStyle(fontSize = 15.sp, lineHeight = 22.sp)
    val small = TextStyle(fontSize = 13.sp, lineHeight = 18.sp)
}

/** A page with its title, and with an arrow back when there is a way back. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageFrame(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val height =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.height
                .toDp()
        }
    val hasTitle = !(WindowInsets.isImeVisible && height < LOW_WINDOW)
    Surface(
        color = MaterialTheme.colorScheme.background,
        // A screen reader says it when the page opens.
        modifier = Modifier.fillMaxSize().semantics { if (title.isNotEmpty()) paneTitle = title },
    ) {
        Box(modifier = Modifier.safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            // On a tablet, lines over the whole width would be hard to read.
            Column(modifier = Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                if (hasTitle) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (onBack != null) IconAction(Icons.Back, stringResource(R.string.app_back), onBack)
                        PageTitle(
                            title,
                            Modifier
                                .weight(1f)
                                .heightIn(min = TOUCH)
                                .padding(start = if (onBack != null) 4.dp else SIDE - 5.dp, end = 4.dp)
                                .padding(vertical = 11.dp),
                        )
                        actions()
                    }
                }
                content()
            }
        }
    }
}

/** A very long one can be scrolled, so that it leaves room for the page. */
@Composable
private fun PageTitle(
    title: String,
    modifier: Modifier,
) {
    val scroll = rememberScrollState()
    val most = with(LocalDensity.current) { Styles.pageTitle.lineHeight.toDp() * TITLE_LINES }
    Text(
        text = title,
        style = Styles.pageTitle,
        modifier =
            modifier
                .heightIn(max = most)
                // Its largest number means that Android has not measured the text yet.
                .verticalScroll(scroll, enabled = scroll.maxValue in 1..<Int.MAX_VALUE)
                .semantics { heading() },
    )
}

/**
 * A place for a message that comes later: a screen reader says it when it
 * appears. The place itself has to be there before, even while it is empty.
 */
@Composable
internal fun Announced(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) = Box(modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) { content() }

/** How far a row with [wider] reaches beyond the text of the page. */
internal val BEYOND = 6.dp

/** Reaches a little beyond its place, so that the ring of the focus does not lie on the row's own text. */
internal fun Modifier.wider(): Modifier =
    layout { row, place ->
        val more = 2 * BEYOND.roundToPx()
        val placed = row.measure(place.copy(minWidth = place.minWidth + more, maxWidth = place.maxWidth + more))
        layout(placed.width - more, placed.height) { placed.place(-more / 2, 0) }
    }

/** Text that a keyboard can go to, which scrolls it into view. For text without a button near it. */
internal fun Modifier.reachable(enabled: Boolean = true): Modifier =
    composed {
        val interactions = remember { MutableInteractionSource() }
        indication(interactions, ripple()).focusable(enabled, interactions)
    }

/** Lets the arrow keys scroll a page that has only text. At its ends they go on to the next button. */
internal fun Modifier.scrolledByKeys(state: ScrollableState): Modifier =
    composed {
        val scope = rememberCoroutineScope()
        val step = with(LocalDensity.current) { KEY_STEP.toPx() }
        val canScroll by remember(state) {
            derivedStateOf { state.canScrollForward || state.canScrollBackward }
        }
        onKeyEvent { event ->
            val by =
                when (event.key) {
                    Key.DirectionDown -> step.takeIf { state.canScrollForward }
                    Key.DirectionUp -> (-step).takeIf { state.canScrollBackward }
                    else -> null
                }
            if (by == null || event.type != KeyEventType.KeyDown) return@onKeyEvent false
            scope.launch { state.scrollBy(by) }
            true
        }.reachable(canScroll)
    }

private val KEY_STEP = 96.dp

/** @param name what a screen reader says */
@Composable
internal fun IconAction(
    icon: ImageVector,
    name: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    quiet: Boolean = false,
) {
    IconButton(onClick = onClick, modifier = modifier.size(TOUCH)) {
        Icon(
            icon,
            contentDescription = name,
            modifier = Modifier.size(if (quiet) 18.dp else 22.dp),
            tint = if (quiet) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
internal fun Line(modifier: Modifier = Modifier) =
    HorizontalDivider(modifier = modifier, color = MaterialTheme.colorScheme.outlineVariant)

@Composable
internal fun SmallText(
    text: String,
    modifier: Modifier = Modifier,
) = Text(text, modifier = modifier, style = Styles.small, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** A frame like the one of a [Field], for buttons and lists. */
@Composable
internal fun Framed(
    modifier: Modifier = Modifier,
    strong: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = CORNER,
        color = colors.surfaceContainer,
        border = border(if (strong) colors.outline else colors.outlineVariant),
        modifier = modifier,
    ) { Box(contentAlignment = Alignment.Center, content = content) }
}

private fun border(
    color: Color,
    width: Dp = 1.dp,
) = BorderStroke(width, color)

/**
 * A line to type in.
 *
 * @param label stands above the field and is what a screen reader calls it
 * @param placeholder shown while the field is empty; without a [label] also its name
 * @param unit stands behind the text
 */
@Composable
internal fun Field(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    unit: String = "",
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    before: (@Composable () -> Unit)? = null,
    after: (@Composable () -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    // The newer kind keeps its text outside the page's state, which must be complete at any moment to be saved.
    @Suppress("DEPRECATION")
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        textStyle = Styles.normal.copy(color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        interactionSource = interactions,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        // The label is inside, so that a screen reader reads both as one.
        decorationBox = { input ->
            Column {
                if (label != null) Text(label, style = Styles.label, modifier = Modifier.padding(bottom = 5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = TOUCH)
                            .border(
                                border(
                                    if (focused) colors.primary else colors.fieldFrame,
                                    if (focused) 2.dp else 1.dp,
                                ),
                                CORNER,
                            ).padding(start = 12.dp, end = if (after == null) 12.dp else 0.dp),
                ) {
                    before?.invoke()
                    // With a unit only as wide as its text, so that the unit follows right behind.
                    val width = if (unit.isEmpty()) Modifier.weight(1f) else Modifier.width(IntrinsicSize.Min)
                    Box(modifier = width.padding(vertical = 8.dp)) {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                style = Styles.normal,
                                color = colors.onSurfaceVariant,
                            )
                        } else if (label == null) {
                            Box(Modifier.size(1.dp).semantics { contentDescription = placeholder })
                        }
                        input()
                    }
                    if (unit.isNotEmpty()) Text(unit, style = Styles.normal, modifier = Modifier.padding(start = 4.dp))
                    after?.invoke()
                }
            }
        },
    )
}
