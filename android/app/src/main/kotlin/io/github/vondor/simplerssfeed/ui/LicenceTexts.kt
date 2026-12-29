// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Context

/**
 * A library in the app, from the list the build writes (app/build.gradle.kts).
 *
 * @property licence its SPDX name
 */
internal data class Library(
    val name: String,
    val version: String,
    val licence: String,
)

/** The texts the build puts into the app's assets. */
internal enum class LicenceText(
    val file: String,
) {
    GPL("gpl.txt"),
    APP_STORES("app-stores.md"),
    APACHE("apache.txt"),
    BSD("bsd.txt"),
}

internal fun Context.read(text: LicenceText): List<String> = paragraphs(asset(text.file), text.file.endsWith(".md"))

internal fun Context.libraries(): List<Library> = libraries(asset("libraries.txt"))

private fun Context.asset(file: String): String = assets.open("licences/$file").use { it.readBytes().decodeToString() }

internal fun libraries(list: String): List<Library> =
    list
        .lines()
        .filter { it.isNotBlank() }
        .map { line -> line.split(' ').let { (name, version, licence) -> Library(name, version, licence) } }

/** The paragraphs of a text whose lines are cut for a wide screen; a phone breaks them anew. */
internal fun paragraphs(
    text: String,
    markdown: Boolean = false,
): List<String> =
    text
        .lines()
        .map { if (markdown) it.replace(MARKS, "") else it }
        .joinToString("\n") { it.trim() }
        .split(Regex("\n{2,}"))
        .map { it.replace('\n', ' ').trim() }
        .filter { it.isNotEmpty() }

/** Headings, quotes, bold and code. */
private val MARKS = Regex("^#+ |^> ?|\\*\\*|`")
