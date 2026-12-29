// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import java.util.Locale

/**
 * A pattern with the meaning it has in the widget: a JavaScript regular
 * expression with the flag "i" and nothing else.
 *
 * The app runs patterns itself instead of handing them to java.util.regex.
 * Android's engine reads patterns differently from the desktop's, and neither
 * can be stopped: an ordinary pattern on an ordinary title can keep it busy for
 * a minute. Here every search has a limit of steps and never recurses over the
 * text, so it behaves on a phone as in the tests.
 *
 * Upper and lower case: pattern and text are both turned into the form
 * JavaScript compares ([fold]). JavaScript without the flag "u" sees an emoji
 * as two characters, and so does this.
 */
class JsRegex private constructor(
    private val program: JsRegexProgram,
) {
    /**
     * Whether the pattern is found anywhere in [text]. When the [limit] ends the
     * search, the answer is false: a title is rather shown than hidden wrongly.
     */
    fun containsMatchIn(
        text: String,
        limit: SearchLimit = SearchLimit(),
    ): Boolean = containsMatchIn(foldAll(text), limit)

    /** The same for a text that [foldAll] has prepared. */
    internal fun containsMatchIn(
        folded: CharArray,
        limit: SearchLimit,
    ): Boolean {
        val search = JsRegexSearch(program, folded, limit.nextSearch())
        return search.find().also { limit.used(search.steps) }
    }

    companion object {
        /** The pattern, or null when JavaScript would call it invalid. */
        fun compile(source: String): JsRegex? =
            try {
                JsRegex(JsRegexProgram.compile(JsRegexParser(source)))
            } catch (_: JsRegexSyntaxException) {
                null
            }

        /** JavaScript's comparison form: upper case where that is one character and keeps ASCII apart. */
        private val FOLDED: CharArray by lazy {
            CharArray(Char.MAX_VALUE.code + 1) { code ->
                val c = code.toChar()
                if (Character.toUpperCase(c) == c) {
                    c
                } else {
                    val upper = c.toString().uppercase(Locale.ROOT)
                    if (upper.length != 1 || (c.code > 127 && upper[0].code < 128)) c else upper[0]
                }
            }
        }

        internal fun fold(c: Char): Char = FOLDED[c.code]

        internal fun foldAll(text: String): CharArray {
            val table = FOLDED
            return CharArray(text.length) { table[text[it].code] }
        }
    }
}

/**
 * How much work the hidden patterns may do for one list. One step is about one
 * character compared, so ordinary patterns need a few hundred for a title.
 *
 * Each search of one pattern in one text gets [PER_SEARCH] steps. After
 * [PER_LIST] steps in all, each further search gets only [PER_SEARCH_LATER],
 * so that a feed made to waste time does not stop ordinary patterns from
 * working on the articles of other feeds. After twice [PER_LIST] nothing more
 * is searched.
 */
class SearchLimit {
    private var total = 0L

    internal fun nextSearch(): Int =
        when {
            total < PER_LIST -> PER_SEARCH
            total < 2 * PER_LIST -> PER_SEARCH_LATER
            else -> 0
        }

    internal fun used(steps: Int) {
        total += steps
    }

    companion object {
        const val PER_SEARCH = 250_000
        const val PER_SEARCH_LATER = 5_000
        const val PER_LIST = 30_000_000L
    }
}
