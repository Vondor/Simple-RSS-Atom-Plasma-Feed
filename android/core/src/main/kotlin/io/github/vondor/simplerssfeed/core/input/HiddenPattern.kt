// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import io.github.vondor.simplerssfeed.core.jsTrim

private const val PATTERN_CHARACTERS = ".*+?^\${}()|[]\\/"

/** Whether [text] is a valid pattern by JavaScript's rules, as on the Plasma widget. */
fun isValidPattern(text: String): Boolean = JsRegex.compile(text) != null

/**
 * The hidden pattern to store for what was typed: a valid pattern as it is,
 * anything else (such as "C++") as one that finds exactly the typed text.
 */
fun hiddenPattern(typed: String): String {
    val text = typed.jsTrim()
    if (isValidPattern(text)) return text
    val out = StringBuilder()
    for (c in text) {
        if (c in PATTERN_CHARACTERS) out.append('\\')
        out.append(c)
    }
    return out.toString()
}
