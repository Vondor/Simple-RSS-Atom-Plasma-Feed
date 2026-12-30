// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.vondor.simplerssfeed.BuildConfig
import io.github.vondor.simplerssfeed.R
import io.github.vondor.simplerssfeed.log.RefreshLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the last refreshes did. It leaves the phone only through the user's own share button. */
@Composable
internal fun RefreshLogScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val log = remember { RefreshLog.of(context) }
    val changes by log.changes.collectAsResumed()
    val read by produceState<List<String>?>(null, changes) {
        value = withContext(Dispatchers.IO) { log.entries() }
    }
    val scope = rememberCoroutineScope()
    PageFrame(stringResource(R.string.app_log), onBack) {
        val list = rememberLazyListState()
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize().scrolledByKeys(list).padding(horizontal = SIDE),
        ) {
            val entries = read ?: return@LazyColumn
            item {
                Column(modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                    Text(stringResource(R.string.app_log_text), style = Styles.normal)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 12.dp),
                    ) {
                        WordButton(stringResource(R.string.app_log_share), entries.isNotEmpty()) {
                            share(context, entries)
                        }
                        WordButton(stringResource(R.string.app_log_clear), entries.isNotEmpty()) {
                            scope.launch(Dispatchers.IO) { log.clear() }
                        }
                    }
                }
            }
            item {
                Announced {
                    if (entries.isEmpty()) Text(stringResource(R.string.app_log_empty), style = Styles.normal)
                }
            }
            items(entries) {
                Text(it, style = Styles.small, modifier = Modifier.padding(vertical = 9.dp))
                Line()
            }
        }
    }
}

private fun share(
    context: Context,
    entries: List<String>,
) {
    val app = "${context.getString(R.string.app_name)} ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}"
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, (listOf(app) + entries).joinToString("\n\n"))
    context.startActivity(Intent.createChooser(send, null))
}
