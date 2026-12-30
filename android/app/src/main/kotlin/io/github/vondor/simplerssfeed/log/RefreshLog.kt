// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.log

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException

/**
 * What the last refreshes did, for the user to read and to share by hand. It
 * stays on the phone, holds no address and no title of a feed, and forgets the
 * oldest entries when it is full.
 *
 * It must never disturb a refresh, so a phone that is too full to write it is
 * no error. All functions read or write a file and may be called from any thread.
 */
internal class RefreshLog(
    private val file: File,
) {
    /** @property text lines in English, the first one with the time */
    @Serializable
    private data class Entry(
        val id: String,
        val text: String,
    )

    private val changeCount = MutableStateFlow(0)

    /** Another number after every change. */
    val changes: StateFlow<Int> = changeCount.asStateFlow()

    /** The entries, the newest first. */
    @Synchronized
    fun entries(): List<String> = read().map { it.text }.asReversed()

    /** Writes the entry [id], over an earlier one with the same id. */
    @Synchronized
    fun write(
        id: String,
        text: String,
    ) {
        val before = read()
        val entry = Entry(id, text)
        val after = if (before.any { it.id == id }) before.map { if (it.id == id) entry else it } else before + entry
        var size = 0
        val kept =
            after.takeLastWhile {
                size += it.text.length
                size <= MAX_CHARS
            }
        try {
            // A file that is written only in part must not take the place of the whole one.
            val new = File(file.path + ".new")
            new.writeText(Json.encodeToString(kept))
            if (!new.renameTo(file)) new.delete()
        } catch (_: IOException) {
            // Nothing is noted then.
        }
        changeCount.update { it + 1 }
    }

    @Synchronized
    fun clear() {
        file.delete()
        changeCount.update { it + 1 }
    }

    private fun read(): List<Entry> =
        try {
            Json.decodeFromString(file.readText())
        } catch (_: IOException) {
            emptyList()
        } catch (_: SerializationException) {
            emptyList()
        }

    companion object {
        /** About two days with one widget and four feeds. Another app can take no more than some 500,000 at once. */
        const val MAX_CHARS = 100_000

        @Volatile
        private var instance: RefreshLog? = null

        /** The app's log, in the folder that Android never backs up or copies to a new phone. */
        fun of(context: Context): RefreshLog =
            instance ?: synchronized(this) {
                instance ?: RefreshLog(File(context.applicationContext.noBackupFilesDir, "refresh-log.json"))
                    .also { instance = it }
            }
    }
}
