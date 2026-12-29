// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import android.content.Context
import android.text.format.DateFormat
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.language.Languages
import java.time.Instant
import java.time.ZoneId
import java.util.Date

/** Times in the phone's short format, with its order of day and month and its 12 or 24 hours, in every language of the app. */
internal class ShownTimes(
    context: Context,
) {
    private val region = Languages.ofRegion(context)
    private val day = DateFormat.getDateFormat(region)
    private val time = DateFormat.getTimeFormat(region)

    fun of(article: Article): String = article.time?.let(::dayAndTime) ?: article.rawDate

    /** When a list was updated: the time alone could be from any day, so an older one has its date too. */
    fun updated(
        at: Long,
        now: Long = System.currentTimeMillis(),
    ): String = if (isSameDay(at, now, ZoneId.systemDefault())) time.format(Date(at)) else dayAndTime(at)

    private fun dayAndTime(at: Long) = Date(at).let { "${day.format(it)} ${time.format(it)}" }
}

internal fun isSameDay(
    first: Long,
    second: Long,
    zone: ZoneId,
): Boolean = listOf(first, second).map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.let { it[0] == it[1] }
