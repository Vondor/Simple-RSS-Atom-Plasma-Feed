// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.vondor.simplerssfeed.BuildConfig
import io.github.vondor.simplerssfeed.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// About and its pages. Everything is in the app, so nothing here needs a
// connection except the two links, which open in the browser.

@Composable
internal fun AboutScreen(
    onBack: () -> Unit,
    onOpen: (Page) -> Unit,
) {
    val context = LocalContext.current
    PageFrame(stringResource(R.string.app_about), onBack) {
        Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(horizontal = SIDE)) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 18.dp),
            ) {
                AppIcon(84.dp)
                Text(
                    stringResource(R.string.app_name),
                    style = Styles.heading,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                SmallText(stringResource(R.string.app_version, BuildConfig.VERSION_NAME))
            }
            AboutRow(R.string.app_licence, R.string.app_licence_short) { onOpen(Page(Screen.LICENCE)) }
            AboutRow(R.string.app_privacy, R.string.app_privacy_short) { onOpen(Page(Screen.PRIVACY)) }
            AboutRow(R.string.app_source_code, R.string.app_source_code_short) {
                openWebPage(context, BuildConfig.REPOSITORY_URL)
            }
            AboutRow(R.string.app_problem, R.string.app_problem_short) { openWebPage(context, BuildConfig.ISSUES_URL) }
            AboutRow(R.string.app_libraries, R.string.app_libraries_short) { onOpen(Page(Screen.LIBRARIES)) }
        }
    }
}

@Composable
private fun AboutRow(
    text: Int,
    details: Int,
    onClick: () -> Unit,
) {
    LinkRow(stringResource(text), stringResource(details), onClick = onClick)
    Line()
}

@Composable
internal fun PrivacyScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    PageFrame(stringResource(R.string.app_privacy), onBack) {
        val scroll = rememberScrollState()
        Column(
            modifier =
                Modifier
                    .scrolledByKeys(scroll)
                    .verticalScroll(scroll)
                    .padding(horizontal = SIDE)
                    .padding(bottom = 24.dp),
        ) {
            listOf(
                R.string.app_privacy_none_title to R.string.app_privacy_none,
                R.string.app_privacy_net_title to R.string.app_privacy_net,
                R.string.app_privacy_server_title to R.string.app_privacy_server,
                R.string.app_privacy_phone_title to R.string.app_privacy_phone,
                R.string.app_privacy_links_title to R.string.app_privacy_links,
                R.string.app_privacy_contact_title to R.string.app_privacy_contact,
            ).forEach { (title, text) ->
                Heading(stringResource(title))
                Text(stringResource(text), style = Styles.normal)
            }
            LinkRow(stringResource(R.string.app_privacy_full), BuildConfig.PRIVACY_URL) {
                openWebPage(context, BuildConfig.PRIVACY_URL)
            }
        }
    }
}

@Composable
internal fun LicenceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val texts by produceState(emptyList<String>() to emptyList<String>()) {
        value = withContext(Dispatchers.IO) { context.read(LicenceText.APP_STORES) to context.read(LicenceText.GPL) }
    }
    val (permission, licence) = texts
    PageFrame(stringResource(R.string.app_licence), onBack) {
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().scrolledByKeys(list).padding(horizontal = SIDE),
        ) {
            item {
                Text(
                    stringResource(R.string.app_licence_text),
                    style = Styles.normal,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (licence.isNotEmpty()) {
                longText(permission.first(), permission.drop(1))
                longText(licence.first(), licence.drop(1))
            }
        }
    }
}

@Composable
internal fun LibrariesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val libraries by produceState(emptyList<Library>()) {
        value = withContext(Dispatchers.IO) { context.libraries() }
    }
    val texts by produceState(emptyList<List<String>>()) {
        value = withContext(Dispatchers.IO) { listOf(LicenceText.APACHE, LicenceText.BSD).map { context.read(it) } }
    }
    PageFrame(stringResource(R.string.app_libraries), onBack) {
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().scrolledByKeys(list).padding(horizontal = SIDE),
        ) {
            item {
                Text(
                    stringResource(R.string.app_libraries_text),
                    style = Styles.normal,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            items(libraries) { library ->
                Column(modifier = Modifier.padding(top = 10.dp).semantics(mergeDescendants = true) {}) {
                    Text(library.name, style = Styles.normal)
                    SmallText("${library.version}, ${library.licence}")
                }
            }
            val used = libraries.map { it.licence }.toSet()
            texts.zip(listOf("Apache-2.0", "BSD-3-Clause")).forEach { (text, name) ->
                if (name in used) longText(name, text)
            }
        }
    }
}

private fun LazyListScope.longText(
    title: String,
    paragraphs: List<String>,
) {
    item { Heading(title, Modifier.padding(top = 16.dp)) }
    items(paragraphs) { Text(it, style = Styles.small, modifier = Modifier.padding(bottom = 9.dp)) }
    item { Text("", modifier = Modifier.padding(bottom = 12.dp)) }
}

@Composable
private fun Heading(
    text: String,
    modifier: Modifier = Modifier,
) = Text(
    text,
    style = Styles.strong,
    modifier = modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() },
)
