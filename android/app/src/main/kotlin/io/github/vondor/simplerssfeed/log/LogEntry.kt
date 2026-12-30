// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.log

import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.net.FeedReport
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.data.LoadedFeeds
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.DurationUnit

/**
 * One refresh in the [RefreshLog]. It is written when it starts, so that one
 * that Android kills can be seen, and again when it ends.
 *
 * @param id another one for every attempt
 * @param title who started it and for which widget
 */
internal class LogEntry(
    private val log: RefreshLog,
    private val id: String,
    title: String,
    private val now: () -> LocalDateTime = LocalDateTime::now,
) : FeedReport {
    private class Ended(
        val time: Duration,
        val error: String?,
    )

    private val lines = mutableListOf("${now().format(DATE)} $title")

    /** By address, which only tells the feeds apart here and is never written. */
    private val ended = ConcurrentHashMap<String, Ended>()

    fun started(phone: List<String>) {
        lines += phone
        log.write(id, (lines + "running, or ended by Android").joinToString("\n"))
    }

    override fun ended(
        url: String,
        time: Duration,
        error: String?,
    ) {
        ended[url] = Ended(time, error)
    }

    /** Feeds are called by their place in the widget's settings. */
    fun loaded(feeds: LoadedFeeds) {
        feeds.urls.forEachIndexed { place, url ->
            val end = ended[url]
            val time = end?.let { String.format(Locale.ROOT, " after %.1f s", it.time.toDouble(DurationUnit.SECONDS)) }
            val error = end?.error?.let { " ($it)" }
            lines += "feed ${place + 1}: ${feeds.results[url].text()}${time.orEmpty()}${error.orEmpty()}"
        }
    }

    /** @param phone what may have changed in the meantime */
    fun finished(
        result: String,
        phone: List<String> = emptyList(),
    ) {
        lines += phone.filter { it !in lines }.map { "at the end: $it" }
        lines += "${now().format(TIME)} $result"
        log.write(id, lines.joinToString("\n"))
    }

    private fun FeedResult<LoadFailure>?.text(): String =
        when (this) {
            null -> {
                "no result"
            }

            is FeedResult.Loaded -> {
                "${articles.size} articles"
            }

            is FeedResult.Failed -> {
                when (val failure = error) {
                    LoadFailure.NoAnswer -> "no answer in time"
                    LoadFailure.NoConnection -> "no connection"
                    LoadFailure.NotAFeed -> "not a feed"
                    is LoadFailure.HttpStatus -> "HTTP status ${failure.code}"
                }
            }
        }

    private companion object {
        val DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT)
    }
}
