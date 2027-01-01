// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LicenceTextsTest {
    @Test
    fun linesAreJoinedToParagraphs() =
        assertEquals(
            listOf("A LICENCE Version 1", "1. You may."),
            paragraphs("   A LICENCE\n   Version 1\n\n\n  1. You\nmay.\n"),
        )

    @Test
    fun theAppStorePermissionShowsNoMarkdown() {
        val text = paragraphs(File("../LICENSE-APP-STORE.md").readText(), markdown = true)
        assertEquals("Additional permission for app stores", text.first())
        assertTrue(text.none { paragraph -> listOf("**", "`", "> ", "# ").any { it in paragraph } })
    }

    @Test
    fun readsTheLibraries() =
        assertEquals(
            listOf(Library("org.example:lib", "1.0", "Apache-2.0")),
            libraries("org.example:lib 1.0 Apache-2.0\n"),
        )
}
