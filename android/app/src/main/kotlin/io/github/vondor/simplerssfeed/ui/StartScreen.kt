// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.res.Resources
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.language.Languages
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/** One card of the start screen. */
private data class WidgetCard(
    val id: Int,
    val name: String,
    val details: String,
)

/** All widgets, or the first step when there is none. */
@Composable
internal fun StartScreen(
    parts: AppParts,
    onOpen: (Page) -> Unit,
) {
    val cards = widgetCards(parts) ?: return PageFrame(stringResource(R.string.app_name), onBack = null) {}
    val context = LocalContext.current
    val language = remember(context, resumeCount()) { Languages.chosen(context) }
    // Pressing the button may do nothing on some home screens, so then the other way is shown as well.
    var tried by rememberSaveable { mutableStateOf(false) }
    val add = {
        parts.widgets.add()
        tried = true
    }
    PageFrame(stringResource(R.string.app_name), onBack = null) {
        Column(modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = SIDE)) {
            if (cards.isEmpty()) {
                FirstStep(parts.widgets.canAdd, add)
            } else {
                cards.forEach { card ->
                    WidgetRow(
                        card,
                        onList = { onOpen(Page(Screen.LIST, card.id)) },
                        onSettings = { onOpen(Page(Screen.SETTINGS, card.id)) },
                    )
                }
                if (parts.widgets.canAdd) BigButton(stringResource(R.string.app_add_another), add)
                Announced { if (tried || !parts.widgets.canAdd) AddHint(parts.widgets.canAdd) }
            }
            Spacer(Modifier.size(24.dp))
        }
        Column(modifier = Modifier.padding(horizontal = SIDE).padding(bottom = 16.dp)) {
            Line()
            LinkRow(stringResource(R.string.app_language), value = languageName(language)) {
                onOpen(Page(Screen.LANGUAGE))
            }
            Line()
            LinkRow(stringResource(R.string.app_about_row)) { onOpen(Page(Screen.ABOUT)) }
        }
    }
}

/** Null until they are read. */
@Composable
private fun widgetCards(parts: AppParts): List<WidgetCard>? {
    val context = LocalContext.current
    val resources = LocalResources.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var ids by remember { mutableStateOf<List<Int>?>(null) }
    LaunchedEffect(lifecycle) {
        // Android does not say when a widget was added, and the home screen's dialog may lie over this page.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                ids = parts.widgets.ids()
                delay(1.seconds)
            }
        }
    }
    val changes by parts.store.changes.collectAsResumed()
    val resumes = resumeCount()
    var cards by remember { mutableStateOf<List<WidgetCard>?>(null) }
    LaunchedEffect(ids, changes, resumes, resources) {
        val times = ShownTimes(context)
        cards =
            ids?.map { id ->
                orNullOnFullPhone {
                    val settings = parts.store.settings(id)
                    val content = parts.store.content(id)
                    WidgetCard(
                        id = id,
                        name = resources.widgetName(settings.title, settings.feedsToLoad),
                        details =
                            if (content.failed.isEmpty()) {
                                val updated = content.lastUpdated?.let { times.updated(it) }
                                resources.feedsLine(settings.feedsToLoad.size, updated)
                            } else if (content.allFeedsFailed) {
                                resources.updatedLine(content, times)
                            } else {
                                resources.failedLine(content).orEmpty()
                            },
                    )
                }
                    ?: WidgetCard(
                        id,
                        resources.getString(R.string.app_name),
                        resources.getString(R.string.app_storage_problem),
                    )
            }
    }
    return cards
}

private fun Resources.feedsLine(
    feeds: Int,
    updated: String?,
): String =
    when {
        feeds == 0 -> getString(R.string.app_no_feeds)
        updated == null -> getQuantityString(R.plurals.app_feeds_not_updated, feeds, feeds)
        else -> getQuantityString(R.plurals.app_feeds_updated, feeds, feeds, updated)
    }

@Composable
private fun FirstStep(
    canAdd: Boolean,
    onAdd: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(top = 50.dp)) {
        AppIcon(110.dp)
        Text(
            stringResource(R.string.app_start_heading),
            style = Styles.heading,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 26.dp).semantics { heading() },
        )
        Text(
            stringResource(R.string.app_start_text),
            style = Styles.normal,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 15.dp, bottom = 15.dp),
        )
        if (canAdd) BigButton(stringResource(R.string.app_add_widget), onAdd)
        AddHint(canAdd)
    }
}

/** How to add a widget by hand; the only way where the home screen has no dialog for it. */
@Composable
private fun AddHint(canAdd: Boolean) =
    Text(
        stringResource(
            if (canAdd) R.string.app_add_if_nothing else R.string.app_add_by_hand,
            stringResource(R.string.app_name),
        ),
        style = if (canAdd) Styles.small else Styles.normal,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(top = 13.dp)
                .wider()
                .reachable()
                .padding(horizontal = BEYOND),
    )

@Composable
private fun BigButton(
    text: String,
    onClick: () -> Unit,
) = Button(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 50.dp),
) { Text(text, style = Styles.strong.copy(fontSize = Styles.normal.fontSize), textAlign = TextAlign.Center) }

private val CARD = RoundedCornerShape(16.dp)

@Composable
private fun WidgetRow(
    card: WidgetCard,
    onList: () -> Unit,
    onSettings: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = CARD,
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier =
                    Modifier
                        .weight(1f)
                        .clickable(null, ripple(focusRingShape = CARD), role = Role.Button, onClick = onList)
                        .padding(14.dp),
            ) {
                AppIcon(40.dp, ring = true)
                Column {
                    Text(
                        card.name,
                        style = Styles.strong,
                        // The page scrolls, and two lines hold little of a large text.
                        maxLines = if (isTextLarge()) Int.MAX_VALUE else 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    SmallText(card.details)
                }
            }
            IconAction(
                Icons.Settings,
                stringResource(R.string.app_settings_of, card.name),
                onSettings,
                Modifier.padding(end = 4.dp),
            )
        }
    }
}

/**
 * A row that leads to another page.
 *
 * @param details below the text
 * @param value what is chosen on that page now
 */
@Composable
internal fun LinkRow(
    text: String,
    details: String? = null,
    value: String? = null,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier =
            Modifier
                .fillMaxWidth()
                .wider()
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 52.dp)
                .padding(horizontal = BEYOND + 2.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text, style = Styles.normal)
            if (details != null) SmallText(details)
        }
        if (value != null) {
            Text(
                value,
                style = Styles.normal,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f).padding(start = 8.dp),
            )
        }
        Icon(Icons.Forward, contentDescription = null, modifier = Modifier.padding(start = 8.dp).size(22.dp))
    }
}

/**
 * The app's round icon.
 *
 * @param ring keeps its dark circle visible on a dark card
 */
@Composable
internal fun AppIcon(
    size: Dp,
    ring: Boolean = false,
) {
    val line = MaterialTheme.colorScheme.outline
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier
                .size(size)
                .clip(CircleShape)
                .background(colorResource(R.color.ic_launcher_background))
                .then(if (ring) Modifier.border(1.5.dp, line, CircleShape) else Modifier),
    ) {
        // Home screens show the inner 72 of the picture's 108 dp.
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * 1.5f),
        )
    }
}
