// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.log

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RefreshLogTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val file by lazy { File(temporary.root, "log.json") }
    private val log by lazy { RefreshLog(file) }

    @Test
    fun showsTheNewestFirstAndWritesAnEntryAnew() {
        log.write("a", "first, running")
        log.write("b", "second")
        log.write("a", "first, done")
        assertEquals(listOf("second", "first, done"), log.entries())
        assertEquals("kept in the file", log.entries(), RefreshLog(file).entries())
        assertEquals(3, log.changes.value)
    }

    @Test
    fun forgetsTheOldestWhenItIsFull() {
        repeat(30) { log.write("$it", "$it ".padEnd(RefreshLog.MAX_CHARS / 10, '.')) }
        assertEquals((29 downTo 20).toList(), log.entries().map { it.substringBefore(' ').toInt() })
        assertTrue(file.length() < 2 * RefreshLog.MAX_CHARS)
    }

    @Test
    fun canBeCleared() {
        log.write("a", "first")
        log.clear()
        assertEquals(emptyList<String>(), log.entries())
        assertTrue(
            temporary.root
                .list()
                .orEmpty()
                .isEmpty(),
        )
    }

    @Test
    fun aBrokenFileIsAnEmptyLog() {
        file.writeText("[{\"id\":")
        assertEquals(emptyList<String>(), log.entries())
        log.write("a", "first")
        assertEquals(listOf("first"), log.entries())
    }

    @Test
    fun aPhoneThatCannotWriteIsNoError() {
        val nowhere = RefreshLog(File(temporary.root, "missing/log.json"))
        nowhere.write("a", "first")
        assertEquals(emptyList<String>(), nowhere.entries())
    }
}
