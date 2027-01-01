// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.model

/**
 * One article of a feed.
 *
 * @property time milliseconds since the epoch, or null when the feed gives no readable date
 * @property rawDate the feed's own date text when it could not be read, otherwise empty;
 * the app shows it as it is, like the widget does
 * @property link a web address or whatever the feed gives; only http and https may be opened
 */
data class Article(
    val title: String,
    val source: String,
    val time: Long?,
    val rawDate: String,
    val link: String,
)
