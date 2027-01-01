// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.StateFlow
import java.io.IOException

/** Another number each time the app comes back to the screen: what depends on the clock or the phone may have changed. */
@Composable
internal fun resumeCount(): Int {
    var count by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        count++
        onPauseOrDispose { }
    }
    return count
}

/** The value while the app is on the screen; nothing is read in the background. */
@Composable
internal fun <T> StateFlow<T>.collectAsResumed(): State<T> = collectAsStateWithLifecycle()

/** Null when the files could not be read or written, which happens on a full phone. */
internal suspend fun <T : Any> orNullOnFullPhone(work: suspend () -> T): T? =
    try {
        work()
    } catch (_: IOException) {
        null
    }
