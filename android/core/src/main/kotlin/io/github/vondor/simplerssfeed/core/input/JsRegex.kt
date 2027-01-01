// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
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
        /** Far more than anyone types; a longer pattern could fill the phone's memory. */
        private const val LONGEST = 5_000

        /** The pattern, or null when JavaScript would call it invalid or it is longer than [LONGEST]. */
        fun compile(source: String): JsRegex? {
            if (source.length > LONGEST) return null
            return try {
                JsRegex(JsRegexProgram.compile(JsRegexParser(source)))
            } catch (_: JsRegexSyntaxException) {
                null
            }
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
 * Every search may use [ALWAYS] steps, however many articles and patterns there
 * are, so ordinary patterns never stop working. A search that needs more takes
 * the rest from [EXTRA_PER_LIST], up to [PER_SEARCH] at once. Once that is used
 * up by a feed or pattern that wastes time, only [ALWAYS] is left.
 */
class SearchLimit {
    private var extraUsed = 0L

    internal fun nextSearch(): Int = if (extraUsed < EXTRA_PER_LIST) PER_SEARCH else ALWAYS

    internal fun used(steps: Int) {
        extraUsed += (steps - ALWAYS).coerceAtLeast(0)
    }

    companion object {
        const val ALWAYS = 25_000
        const val PER_SEARCH = 250_000
        const val EXTRA_PER_LIST = 30_000_000L
    }
}
