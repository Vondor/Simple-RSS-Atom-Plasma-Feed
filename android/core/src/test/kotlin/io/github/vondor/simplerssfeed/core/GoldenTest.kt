// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core

import io.github.vondor.simplerssfeed.core.feed.FeedDates
import io.github.vondor.simplerssfeed.core.feed.FeedParser
import io.github.vondor.simplerssfeed.core.input.JsRegex
import io.github.vondor.simplerssfeed.core.input.hiddenPattern
import io.github.vondor.simplerssfeed.core.input.isValidPattern
import io.github.vondor.simplerssfeed.core.input.normalizeFeedUrl
import io.github.vondor.simplerssfeed.core.list.ArticleList
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.list.combineResults
import io.github.vondor.simplerssfeed.core.model.Article
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import java.time.ZoneId

/**
 * Compares this code with what the widget's feedparser.js answered. The files
 * are written by android/tools/export-golden.py; never edit them by hand.
 */
@RunWith(Parameterized::class)
class GoldenTest(
    private val name: String,
    private val zone: ZoneId,
    private val case: JsonObject,
) {
    @Test
    fun answersLikeTheWidget() {
        val function = case.getValue("fn").jsonPrimitive.content
        val expected = case.getValue("result")
        val actual = answer(function, case.getValue("args").jsonArray)
        if (name in KNOWN_DIFFERENCES) {
            assertNotEquals("$name now agrees: remove it from KNOWN_DIFFERENCES", expected, actual)
        } else {
            assertEquals(name, expected, actual)
        }
    }

    private fun answer(
        function: String,
        args: JsonArray,
    ): JsonElement =
        when (function) {
            "parseFeed" -> parseFeed(args)

            "parseDate" -> JsonPrimitive(FeedDates.parse(args.text(0), zone))

            "isFeedText" -> JsonPrimitive(FeedParser.isFeed(args.text(0)))

            "mergeArticles" -> list(ArticleList.merge(articles(args[0]), strings(args[1])))

            "filterArticles" -> list(ArticleList.search(articles(args[0]), args.text(1)))

            "combineResults" -> combine(args)

            // The original answers "" for "no web address", Kotlin null.
            "normalizeFeedUrl" -> JsonPrimitive(normalizeFeedUrl(args.text(0)) ?: "")

            "blacklistPattern" -> JsonPrimitive(hiddenPattern(args.text(0)))

            "isValidPattern" -> JsonPrimitive(isValidPattern(args.text(0)))

            "hides" -> hides(args.text(0), strings(args[1]))

            else -> error("No Kotlin counterpart for $function")
        }

    private fun parseFeed(args: JsonArray): JsonElement {
        val limits = args.getOrNull(3)?.jsonObject
        val articles =
            FeedParser.parse(
                args.text(0),
                args.text(1),
                args.text(2),
                maxChars = limits?.get("maxChars")?.jsonPrimitive?.int ?: FeedParser.MAX_FEED_CHARS,
                maxItems = limits?.get("maxItems")?.jsonPrimitive?.int ?: FeedParser.MAX_ITEMS_PER_FEED,
                zone = zone,
            )
        return JsonArray(
            articles.map {
                buildJsonObject {
                    put("title", JsonPrimitive(it.title))
                    put("source", JsonPrimitive(it.source))
                    put("time", JsonPrimitive(it.time))
                    put("rawDate", JsonPrimitive(it.rawDate))
                    put("link", JsonPrimitive(it.link))
                }
            },
        )
    }

    private fun hides(
        pattern: String,
        texts: List<String>,
    ): JsonElement {
        val regex = JsRegex.compile(pattern) ?: return JsonNull
        // An empty pattern hides nothing, whatever it would match.
        return JsonArray(texts.map { JsonPrimitive(pattern.jsTrim() != "" && regex.containsMatchIn(it)) })
    }

    private fun combine(args: JsonArray): JsonElement {
        val results =
            args[1].jsonObject.mapValues { (_, value) ->
                val loaded = value.jsonObject["articles"]
                if (loaded != null) {
                    FeedResult.Loaded(articles(loaded))
                } else {
                    FeedResult.Failed(
                        value.jsonObject
                            .getValue("error")
                            .jsonPrimitive.content,
                    )
                }
            }
        val previous = (args[2] as? JsonObject).orEmpty().mapValues { articles(it.value) }
        val combined = combineResults(strings(args[0]), results, previous)
        return buildJsonObject {
            put("kept", JsonObject(combined.kept.mapValues { list(it.value) }))
            put("articles", list(combined.articles))
            put(
                "failed",
                JsonArray(
                    combined.failed.map {
                        buildJsonObject {
                            put("url", JsonPrimitive(it.url))
                            put("error", JsonPrimitive(it.error ?: ""))
                        }
                    },
                ),
            )
            put("answered", JsonPrimitive(combined.answered))
        }
    }

    private fun strings(value: JsonElement): List<String> =
        (value as? JsonArray).orEmpty().map { it.jsonPrimitive.content }

    /** The original's articles; its formatted date is not part of the app's. */
    private fun articles(value: JsonElement): List<Article> =
        value.jsonArray.map {
            val fields = it.jsonObject
            Article(
                title = fields.getValue("title").jsonPrimitive.content,
                source = fields.getValue("source").jsonPrimitive.content,
                time = fields.getValue("timestamp").jsonPrimitive.long,
                rawDate = fields.getValue("date").jsonPrimitive.content,
                link = fields.getValue("link").jsonPrimitive.content,
            )
        }

    private fun list(articles: List<Article>): JsonElement =
        JsonArray(
            articles.map {
                buildJsonObject {
                    put("title", JsonPrimitive(it.title))
                    put("source", JsonPrimitive(it.source))
                    put("date", JsonPrimitive(it.rawDate))
                    put("timestamp", JsonPrimitive(it.time))
                    put("link", JsonPrimitive(it.link))
                }
            },
        )

    /** A text argument; a missing one is "", and "$join" stands for a long text. */
    private fun JsonArray.text(index: Int): String =
        when (val value = this[index]) {
            is JsonPrimitive -> {
                value.contentOrNull ?: ""
            }

            else -> {
                value.jsonObject.getValue("\$join").jsonArray.joinToString("") {
                    it.jsonArray[0]
                        .jsonPrimitive.content
                        .repeat(it.jsonArray[1].jsonPrimitive.int)
                }
            }
        }

    companion object {
        /**
         * Where this code answers differently. The test fails when one of them
         * starts to agree, so the list stays true.
         */
        private val KNOWN_DIFFERENCES =
            setOf(
                // Qt's sort mixes up equal dates; here they keep the order of the feed.
                "merge: equal dates keep their order",
                // Side effects of JavaScript objects: "&constructor;" becomes program
                // text there, and an article with such a link is never shown.
                "title: name every JavaScript object has",
                "merge: link that is a name every JavaScript object has",
                // JavaScript forgets a group's text at each repetition; Java and Android keep it.
                "pattern: ^(?:(a)|b)*\\1c$",
                // The engine reads the hour as the day (10 November) here.
                "date: 2026-11-17 10",
                // Forms that no feed standard knows; shown as text here.
                "date: 2026-11-17 10:00:00 UTC-02:00",
            )

        private val FILES = listOf("widget", "reading", "lists", "berlin")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun cases(): List<Array<Any>> =
            FILES.flatMap { file ->
                val text = GoldenTest::class.java.getResource("/golden/$file.json")!!.readText()
                val golden = Json.parseToJsonElement(text).jsonObject
                val zone = ZoneId.of(golden.getValue("zone").jsonPrimitive.content)
                golden.getValue("cases").jsonArray.map {
                    arrayOf(
                        it.jsonObject
                            .getValue("name")
                            .jsonPrimitive.content,
                        zone,
                        it.jsonObject,
                    )
                }
            }
    }
}
