// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.feed

import io.github.vondor.simplerssfeed.core.hasAsciiIgnoreCase
import io.github.vondor.simplerssfeed.core.isJsWord

/**
 * Finds the address in `<link>` tags. The attributes are not taken apart: like
 * the original, this looks for `rel=` and `href=` with their quotes inside the
 * tag, and the last match in a tag counts.
 */
internal object FeedLinks {
    private const val LINK = "<link"
    private const val HREF = "href="
    private const val REL = "rel="
    private val ALTERNATE = quoted(REL, "alternate")
    private val NOT_PERMANENT = quoted("ispermalink=", "false")

    private class Href(
        val start: Int,
        val value: String,
        val end: Int,
    )

    /** The address of the first link with rel="alternate", or null. */
    fun alternateHref(content: String): String? =
        forEachTag(content, 0, wholeName = true) { from, end ->
            val href = lastHref(content, from, end, wholeWord = true)
            if (href != null && hasAlternate(content, from, href.start)) href.value else null
        } ?: forEachTag(content, 0, wholeName = true) { from, end ->
            hrefBeforeAlternate(content, from, end)
        }

    /** The first address in any link tag, or null. */
    fun firstHref(content: String): String? =
        forEachTag(content, 1, wholeName = false) { from, end ->
            lastHref(content, from, end, wholeWord = false)?.value
        }

    /** Whether a guid's attributes say isPermaLink="false". */
    fun isNoPermalink(attributes: String): Boolean =
        attributes.indices.any { at ->
            startsWord(attributes, at) && NOT_PERMANENT.any { attributes.hasAsciiIgnoreCase(it, at) }
        }

    private fun quoted(
        name: String,
        value: String,
    ): List<String> = listOf("'", "\"").flatMap { a -> listOf("'", "\"").map { b -> name + a + value + b } }

    /**
     * Calls [find] with the inside of each link tag, from [skip] characters after
     * the name to the next ">". A start inside a tag already searched is left out:
     * it could only find what was not found there.
     */
    private inline fun forEachTag(
        content: String,
        skip: Int,
        wholeName: Boolean,
        find: (Int, Int) -> String?,
    ): String? {
        var at = content.indexOf(LINK)
        while (at >= 0) {
            val name = at + LINK.length
            if (wholeName && name < content.length && isJsWord(content[name])) {
                at = content.indexOf(LINK, name)
                continue
            }
            val end = content.indexOf('>', name).let { if (it < 0) content.length else it }
            if (name + skip <= end) {
                val found = find(name + skip, end)
                if (found != null) return found
            }
            at = content.indexOf(LINK, end)
        }
        return null
    }

    /** The last `href="..."` that starts in the range; its value may reach beyond it. */
    private fun lastHref(
        content: String,
        from: Int,
        end: Int,
        wholeWord: Boolean,
    ): Href? {
        var at = end
        while (at > from) {
            at = lastIndexIn(content, HREF, from, at)
            if (at < 0) return null
            val open = at + HREF.length
            if (open < end && isQuote(content[open]) && (!wholeWord || startsWord(content, at))) {
                val close = nextQuote(content, open + 1)
                if (close > open + 1) return Href(at, content.substring(open + 1, close), close + 1)
            }
        }
        return null
    }

    private fun hrefBeforeAlternate(
        content: String,
        from: Int,
        end: Int,
    ): String? {
        var href = lastHref(content, from, end, wholeWord = true) ?: return null
        if (href.end > end) {
            // Only the last value can hold a ">"; the tag then goes on behind it.
            val tagEnd = content.indexOf('>', href.end).let { if (it < 0) content.length else it }
            if (lastAlternate(content, href.end, tagEnd) >= 0) return href.value
        }
        val alternate = lastAlternate(content, from, end)
        while (alternate < href.end) {
            href = lastHref(content, from, href.start, wholeWord = true) ?: return null
        }
        return href.value
    }

    /** Where the last `rel="alternate"` in the range starts, or -1. */
    private fun lastAlternate(
        content: String,
        from: Int,
        end: Int,
    ): Int {
        var at = end
        while (at > from) {
            at = lastIndexIn(content, REL, from, at)
            if (at < 0) return -1
            if (isAlternate(content, at, end)) return at
        }
        return -1
    }

    private fun hasAlternate(
        content: String,
        from: Int,
        end: Int,
    ): Boolean = lastAlternate(content, from, end) >= 0

    /** Where the last [wanted] starts from [from] on and before [before], or -1; the rest of the text is not searched. */
    private fun lastIndexIn(
        content: String,
        wanted: String,
        from: Int,
        before: Int,
    ): Int {
        for (at in before - 1 downTo from) if (content.startsWith(wanted, at)) return at
        return -1
    }

    private fun isAlternate(
        content: String,
        at: Int,
        end: Int,
    ): Boolean = startsWord(content, at) && ALTERNATE.any { at + it.length <= end && content.startsWith(it, at) }

    private fun startsWord(
        text: String,
        at: Int,
    ): Boolean = at == 0 || !isJsWord(text[at - 1])

    private fun isQuote(c: Char): Boolean = c == '"' || c == '\''

    private fun nextQuote(
        text: String,
        from: Int,
    ): Int {
        for (i in from until text.length) if (isQuote(text[i])) return i
        return -1
    }
}
