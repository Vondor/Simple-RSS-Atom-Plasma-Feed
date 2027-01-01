// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.feed

import io.github.vondor.simplerssfeed.core.hasAsciiIgnoreCase
import io.github.vondor.simplerssfeed.core.isJsWord
import io.github.vondor.simplerssfeed.core.jsTrim
import io.github.vondor.simplerssfeed.core.model.Article
import java.time.ZoneId

/**
 * Reads RSS and Atom documents with the rules of the widget's feedparser.js.
 *
 * The original uses regular expressions with "as little as possible" parts over
 * the whole document. Android's engine keeps a stack for those, so this class
 * searches by hand. Each search gives up as soon as no later start can succeed,
 * so broken documents take no longer than good ones.
 */
object FeedParser {
    /** A feed is read up to this many characters (widget decision D-018). */
    const val MAX_FEED_CHARS = 2_000_000

    /** At most this many articles are taken, in document order (D-018). */
    const val MAX_ITEMS_PER_FEED = 100

    private val DATE_TAGS = listOf("published", "pubDate", "dc:date", "updated")
    private val FEED_TAGS = listOf("rss", "feed", "rdf:RDF")

    /**
     * Turns one document into articles; broken or empty text gives none.
     *
     * @param noTitle the text for an article without a title
     * @param zone the zone for dates written without one
     */
    fun parse(
        document: String,
        sourceUrl: String,
        noTitle: String,
        maxChars: Int = MAX_FEED_CHARS,
        maxItems: Int = MAX_ITEMS_PER_FEED,
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<Article> {
        val xml = if (document.length > maxChars) document.substring(0, maxChars) else document
        val source = feedTitle(xml).ifEmpty { sourceUrl }
        val articles = ArrayList<Article>()
        val items = ItemFinder(xml)
        while (articles.size < maxItems) {
            val content = items.next() ?: break
            val pubDate = publishedText(content)
            val time = FeedDates.parse(pubDate, zone)
            articles +=
                Article(
                    title = findElement(content, "title")?.let { FeedText.stripTags(it.content) } ?: noTitle,
                    source = source,
                    time = time,
                    rawDate = if (time == null) pubDate else "",
                    link = articleLink(content),
                )
        }
        return articles
    }

    /** Whether a document is a feed at all, so a login or error page is reported as a failure. */
    fun isFeed(document: String): Boolean = FEED_TAGS.any { findTag(document, it, 0) >= 0 }

    /** The feed's own title: the first before the first article, not that of a channel image. */
    private fun feedTitle(xml: String): String {
        val firstItem = listOf("item", "entry").map { findTag(xml, it, 0) }.filter { it >= 0 }.minOrNull()
        val head = xml.substring(0, firstItem ?: xml.length)
        val withoutImages = StringBuilder()
        var from = 0
        while (true) {
            val image = findElement(head, "image", from) ?: break
            withoutImages.append(head, from, image.start)
            from = image.end
        }
        withoutImages.append(head, from, head.length)
        return findElement(withoutImages.toString(), "title")?.let { FeedText.stripTags(it.content) } ?: ""
    }

    /** The first date found: when the article was published, and only then when it was changed. */
    private fun publishedText(content: String): String {
        for (tag in DATE_TAGS) {
            val text = findElement(content, tag)?.let { FeedText.stripTags(it.content) }
            if (!text.isNullOrEmpty()) return text
        }
        return ""
    }

    private fun articleLink(content: String): String {
        val alternate = FeedLinks.alternateHref(content)
        val link =
            if (alternate != null) {
                FeedText.attributeText(alternate)
            } else {
                val element = findElement(content, "link", wholeName = false)?.content
                if (element != null && element.jsTrim() != "" && !element.contains("href=")) {
                    FeedText.stripTags(element)
                } else {
                    FeedLinks.firstHref(content)?.let(FeedText::attributeText) ?: ""
                }
            }
        return link.ifEmpty { permalink(content) }
    }

    /** RSS 2.0: a guid that is a web address and not marked otherwise names the article's page. */
    private fun permalink(content: String): String {
        val guid = findElement(content, "guid") ?: return ""
        if (FeedLinks.isNoPermalink(guid.attributes)) return ""
        val text = FeedText.stripTags(guid.content)
        val isWeb = text.hasAsciiIgnoreCase("http://", 0) || text.hasAsciiIgnoreCase("https://", 0)
        return if (isWeb) text else ""
    }

    /** Walks through the `<item>` and `<entry>` elements of a document. */
    private class ItemFinder(
        private val xml: String,
    ) {
        private val names = arrayOf("item", "entry")
        private val nextStart = IntArray(names.size) { findTag(xml, names[it], 0) }
        private var from = 0

        /** The content of the next article, or null at the end. */
        fun next(): String? {
            while (true) {
                for (i in names.indices) {
                    if (nextStart[i] in 0 until from) nextStart[i] = findTag(xml, names[i], from)
                }
                val i = names.indices.filter { nextStart[it] >= 0 }.minByOrNull { nextStart[it] } ?: return null
                val element = elementAt(xml, names[i], nextStart[i])
                if (element == null) {
                    // Without an end tag from here on, no later start of this name has one.
                    nextStart[i] = -1
                } else {
                    from = element.end
                    return element.content
                }
            }
        }
    }
}

/** An element from its "<" to the end of its end tag. */
internal class Element(
    val start: Int,
    val attributes: String,
    val content: String,
    val end: Int,
)

/**
 * The first `<name ...>...</name>` at or after [from]. With [wholeName] a longer
 * name such as `<items>` does not count; the original leaves that out for links.
 */
internal fun findElement(
    text: String,
    name: String,
    from: Int = 0,
    wholeName: Boolean = true,
): Element? {
    val start = if (wholeName) findTag(text, name, from) else text.indexOf("<$name", from)
    // When this start has no end tag behind it, no later start has one either.
    return if (start < 0) null else elementAt(text, name, start)
}

private fun elementAt(
    text: String,
    name: String,
    start: Int,
): Element? {
    val attributes = start + 1 + name.length
    val tagEnd = text.indexOf('>', attributes)
    if (tagEnd < 0) return null
    val closing = "</$name>"
    val close = text.indexOf(closing, tagEnd + 1)
    if (close < 0) return null
    return Element(
        start,
        text.substring(attributes, tagEnd),
        text.substring(tagEnd + 1, close),
        close + closing.length,
    )
}

/** Where `<name` starts at or after [from] with the name ending there, or -1. */
private fun findTag(
    text: String,
    name: String,
    from: Int,
): Int {
    val open = "<$name"
    var at = text.indexOf(open, from)
    while (at >= 0) {
        val after = at + open.length
        if (after == text.length || !isJsWord(text[after])) return at
        at = text.indexOf(open, after)
    }
    return -1
}
