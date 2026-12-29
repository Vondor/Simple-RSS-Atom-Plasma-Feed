// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core

import io.github.vondor.simplerssfeed.core.feed.FeedDates
import io.github.vondor.simplerssfeed.core.feed.FeedParser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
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
                // "&constructor;" becomes program text in JavaScript.
                "title: name every JavaScript object has",
                // The engine reads the hour as the day (10 November) here.
                "date: 2026-11-17 10",
                // Forms that no feed standard knows; shown as text here.
                "date: 2026-11-17 10:00:00 UTC-02:00",
            )

        private val FILES = listOf("widget", "reading", "berlin")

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
