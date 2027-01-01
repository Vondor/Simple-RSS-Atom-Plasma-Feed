// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.core.list.ArticleList
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.refresh.WidgetContent
import io.github.vondor.simplerssfeed.language.Languages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

// A feed's title can be as long as the whole feed; nobody reads more than this.
private const val MAX_TITLE = 1_000
private const val MAX_SOURCE = 200

// Together a second and a half.
private const val KEYBOARD_TRIES = 10
private const val KEYBOARD_WAIT_MS = 150L

// Loading a feed ends after 15 seconds, and Android may take a moment to begin.
private val LONGEST_REFRESH = 30.seconds

/**
 * All articles of a widget.
 *
 * @param search opens the keyboard for the search field, the first time only
 */
@Composable
internal fun ListScreen(
    parts: AppParts,
    widgetId: Int,
    search: Boolean,
    onBack: () -> Unit,
    onSettings: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val resumes = resumeCount()
    val changes by parts.store.changes.collectAsResumed()
    var loaded by remember { mutableStateOf<Loaded?>(null) }
    LaunchedEffect(changes, resumes) {
        loaded =
            orNullOnFullPhone {
                val feeds = parts.store.settings(widgetId).feedsToLoad
                Loaded(Languages.titlesIn(context, parts.store.content(widgetId)), feeds)
            } ?: Loaded(null, emptyList())
    }

    var query by rememberSaveable { mutableStateOf("") }
    var showFailures by rememberSaveable { mutableStateOf(false) }
    // The number of the last change before the refresh; the next one is its result.
    var refreshingSince by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(refreshingSince) {
        val since = refreshingSince ?: return@LaunchedEffect
        withTimeoutOrNull(LONGEST_REFRESH) { parts.store.changes.first { it != since } }
        refreshingSince = null
    }

    val content = loaded?.content
    PageFrame(
        title = loaded?.let { resources.widgetName(it.content?.title.orEmpty(), it.feeds) }.orEmpty(),
        onBack = onBack,
        actions = {
            RefreshAction(refreshing = refreshingSince != null) {
                refreshingSince = parts.store.changes.value
                parts.refreshes.refreshNow(widgetId)
            }
            IconAction(Icons.Settings, stringResource(R.string.app_settings), onSettings)
        },
    ) {
        SearchField(query, { query = it }, openKeyboard = search)
        Announced { if (loaded != null && content == null) Note(stringResource(R.string.app_storage_problem)) }
        if (content != null) Articles(content, query, resumes, refreshingSince != null) { showFailures = true }
    }
    if (showFailures && content != null && content.failed.isNotEmpty()) {
        FailureDialog(content, onSettings = {
            showFailures = false
            onSettings()
        }, onClose = { showFailures = false })
    }
}

/** @property content null when it could not be read */
private class Loaded(
    val content: WidgetContent?,
    val feeds: List<String>,
)

@Composable
private fun RefreshAction(
    refreshing: Boolean,
    onClick: () -> Unit,
) {
    val state = if (refreshing) stringResource(R.string.app_refreshing) else ""
    val turning =
        if (refreshing) {
            val angle by rememberInfiniteTransition().animateFloat(
                initialValue = 0f,
                targetValue = 360f,
                animationSpec = infiniteRepeatable(tween(durationMillis = 1_000, easing = LinearEasing)),
            )
            Modifier.graphicsLayer { rotationZ = angle }
        } else {
            Modifier
        }
    IconAction(
        Icons.Refresh,
        stringResource(R.string.app_refresh),
        onClick,
        turning.semantics { if (refreshing) stateDescription = state },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SearchField(
    query: String,
    onChange: (String) -> Unit,
    openKeyboard: Boolean,
) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    // Also typing on after the phone was turned.
    var typing by rememberSaveable { mutableStateOf(openKeyboard) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val window = LocalWindowInfo.current
    val keyboardIsOpen by rememberUpdatedState(WindowInsets.isImeVisible)
    LaunchedEffect(Unit) {
        if (!typing) return@LaunchedEffect
        focus.requestFocus()
        // Android opens a keyboard only for the window in front, and not while it still connects the two.
        snapshotFlow { window.isWindowFocused }.first { it }
        repeat(KEYBOARD_TRIES) {
            if (!typing || keyboardIsOpen) return@LaunchedEffect
            keyboard?.show()
            delay(KEYBOARD_WAIT_MS)
        }
    }
    var focused by remember { mutableStateOf(false) }
    Field(
        value = query,
        onValueChange = onChange,
        placeholder = stringResource(R.string.app_search),
        modifier =
            Modifier.padding(horizontal = SIDE, vertical = 6.dp).focusRequester(focus).onFocusChanged {
                // The first call comes before the field has got back what it had.
                // The last one comes when Android takes the window down, still in time to be saved: nobody left the field.
                val left = focused && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                if (left || it.hasFocus) typing = it.hasFocus
                focused = it.hasFocus
            },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        // The list is already narrowed down; the key makes room to read it, also after the phone was turned.
        keyboardActions =
            KeyboardActions(onSearch = {
                keyboard?.hide()
                focusManager.clearFocus()
            }),
        before = {
            Icon(
                Icons.Search,
                contentDescription = null,
                modifier = Modifier.padding(end = 8.dp).size(22.dp),
            )
        },
        after = {
            if (query.isNotEmpty()) {
                IconAction(Icons.Clear, stringResource(R.string.app_clear_search), { onChange("") })
            }
        },
    )
}

@Composable
private fun Articles(
    content: WidgetContent,
    query: String,
    resumes: Int,
    refreshing: Boolean,
    onFailures: () -> Unit,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    // Read again after a change of the phone's clock settings.
    val times = remember(context, resumes) { ShownTimes(context) }
    var shown by remember { mutableStateOf<List<Article>?>(null) }
    LaunchedEffect(content, query) {
        shown = withContext(Dispatchers.Default) { ArticleList.search(content.articles, query) }
    }
    val articles = shown ?: return
    val list = rememberLazyListState()
    var searched by rememberSaveable { mutableStateOf(query) }
    LaunchedEffect(query) {
        if (searched != query) list.scrollToItem(0)
        searched = query
    }

    LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
        item {
            Column(modifier = Modifier.padding(horizontal = SIDE)) {
                SmallText(
                    // In words too, because the symbol stands still on a phone without animations.
                    if (refreshing) stringResource(R.string.app_refreshing) else resources.updatedLine(content, times),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                resources.failedLine(content)?.let { FailedLine(it, onFailures) }
                Line(Modifier.padding(top = 10.dp, bottom = 2.dp))
            }
            Announced {
                if (articles.isEmpty()) {
                    Note(stringResource(if (query.isEmpty()) R.string.app_no_articles else R.string.app_nothing_found))
                }
            }
        }
        itemsIndexed(articles) { _, article -> ArticleItem(article, times.of(article)) }
    }
}

/** Touch areas are taller than the line, which stands at the top as in the picture. */
@Composable
private fun FailedLine(
    text: String,
    onClick: () -> Unit,
) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier =
            Modifier
                .fillMaxWidth()
                .wider()
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .heightIn(min = TOUCH)
                .padding(horizontal = BEYOND),
    ) {
        Text(
            text,
            style = Styles.small.merge(fontWeight = Styles.label.fontWeight),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun ArticleItem(
    article: Article,
    date: String,
) {
    val context = LocalContext.current
    val action =
        if (webAddress(article.link) != null) {
            Modifier.clickable { openWebPage(context, article.link) }
        } else {
            Modifier.semantics(mergeDescendants = true) {}.reachable()
        }
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(action)
                .heightIn(min = TOUCH)
                .padding(horizontal = SIDE, vertical = 9.dp),
    ) {
        Text(article.title.take(MAX_TITLE), style = Styles.strong)
        val details = listOf(article.source.take(MAX_SOURCE), date).filter { it.isNotEmpty() }
        Text(
            details.joinToString(" - "),
            style = Styles.small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun Note(text: String) =
    Text(
        text,
        style = Styles.normal.copy(fontStyle = FontStyle.Italic),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 32.dp),
    )

/** Which feeds failed and why, as on the home screen. */
@Composable
internal fun FailureDialog(
    content: WidgetContent,
    onSettings: () -> Unit,
    onClose: () -> Unit,
) {
    val resources = LocalResources.current
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onClose,
        containerColor = colors.surfaceContainer,
        textContentColor = colors.onSurface,
        text = {
            val scroll = rememberScrollState()
            Column(
                modifier =
                    Modifier
                        .wider()
                        .scrolledByKeys(scroll)
                        .padding(horizontal = BEYOND)
                        .verticalScroll(scroll),
            ) {
                // Inside, because a large heading above it would leave the reasons no room.
                Text(
                    resources.failedLine(content).orEmpty(),
                    style = Styles.heading,
                    modifier = Modifier.padding(bottom = 16.dp).semantics { heading() },
                )
                content.failed.forEach {
                    Text(resources.reason(it), style = Styles.normal, modifier = Modifier.padding(bottom = 12.dp))
                }
                Text(
                    stringResource(R.string.app_check_address),
                    style = Styles.normal,
                    color = colors.onSurfaceVariant,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onSettings, modifier = Modifier.heightIn(min = TOUCH)) {
                Text(stringResource(R.string.app_settings), style = Styles.strong)
            }
        },
        confirmButton = {
            TextButton(onClick = onClose, modifier = Modifier.heightIn(min = TOUCH)) {
                Text(stringResource(R.string.app_close), style = Styles.strong)
            }
        },
    )
}
