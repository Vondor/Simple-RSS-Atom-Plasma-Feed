// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.core.Serializer
import io.github.vondor.simplerssfeed.core.list.FailedFeed
import io.github.vondor.simplerssfeed.core.model.Article
import io.github.vondor.simplerssfeed.core.model.WidgetSettings
import io.github.vondor.simplerssfeed.core.net.LoadFailure
import io.github.vondor.simplerssfeed.core.refresh.KeptFeed
import io.github.vondor.simplerssfeed.core.refresh.WidgetState
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.InputStream
import java.io.OutputStream

// The files of a widget as they are on the phone. The names here are the names
// in the files: from the first Beta on, a change needs a new version number
// and code that still reads the old one.

/** Both files name their version first; there is only this one so far. */
internal const val FORMAT_VERSION = 1

internal interface Stored {
    val formatVersion: Int
}

@Serializable
internal data class StoredSettings(
    override val formatVersion: Int,
    val title: String,
    val refreshMinutes: Int,
    val feeds: List<String>,
    val hiddenPatterns: List<String>,
    /** Null in files from before there was this setting. */
    val showSearch: Boolean? = null,
) : Stored {
    constructor(settings: WidgetSettings) : this(
        FORMAT_VERSION,
        settings.title,
        settings.refreshMinutes.coerceIn(WidgetSettings.REFRESH_MINUTES),
        settings.feeds,
        settings.hiddenPatterns,
        settings.showSearch,
    )

    fun toSettings() =
        WidgetSettings(
            title,
            refreshMinutes.coerceIn(WidgetSettings.REFRESH_MINUTES),
            feeds,
            hiddenPatterns,
            showSearch ?: true,
        )
}

@Serializable
internal data class StoredArticles(
    override val formatVersion: Int,
    val lastUpdated: Long? = null,
    val feeds: List<StoredFeed> = emptyList(),
    val failed: List<StoredFailure> = emptyList(),
) : Stored {
    constructor(state: WidgetState) : this(
        FORMAT_VERSION,
        state.lastUpdated,
        state.kept.map { (url, feed) -> StoredFeed(url, feed.loadedAt, feed.articles.map(::StoredArticle)) },
        state.failed.map { StoredFailure(it.url, it.error?.code, (it.error as? LoadFailure.HttpStatus)?.code) },
    )

    fun toState() =
        WidgetState(
            feeds.associate { feed -> feed.url to KeptFeed(feed.articles.map { it.toArticle() }, feed.loadedAt) },
            lastUpdated,
            failed.map { FailedFeed(it.url, it.toFailure()) },
        )
}

@Serializable
internal data class StoredFeed(
    val url: String,
    val loadedAt: Long,
    val articles: List<StoredArticle>,
)

@Serializable
internal data class StoredArticle(
    val title: String,
    val source: String,
    val time: Long? = null,
    val rawDate: String = "",
    val link: String = "",
) {
    constructor(article: Article) : this(
        article.title,
        article.source,
        article.time,
        article.rawDate,
        article.link,
    )

    fun toArticle() = Article(title, source, time, rawDate, link)
}

/** The reason as a code, so it is shown in the language the app has then. */
@Serializable
internal data class StoredFailure(
    val url: String,
    val reason: String? = null,
    val status: Int? = null,
) {
    fun toFailure(): LoadFailure? =
        when (reason) {
            "noAnswer" -> LoadFailure.NoAnswer
            "noConnection" -> LoadFailure.NoConnection
            "notAFeed" -> LoadFailure.NotAFeed
            "httpStatus" -> status?.let(LoadFailure::HttpStatus)
            else -> null
        }
}

private val LoadFailure.code: String
    get() =
        when (this) {
            LoadFailure.NoAnswer -> "noAnswer"
            LoadFailure.NoConnection -> "noConnection"
            LoadFailure.NotAFeed -> "notAFeed"
            is LoadFailure.HttpStatus -> "httpStatus"
        }

/** Reads and writes one file; anything unreadable or from a newer app counts as broken. */
internal class StoredSerializer<T : Stored>(
    private val serializer: KSerializer<T>,
) : Serializer<T?> {
    /** No file yet. */
    override val defaultValue: T? = null

    override suspend fun readFrom(input: InputStream): T {
        val stored =
            try {
                json.decodeFromString(serializer, input.readBytes().decodeToString())
            } catch (e: IllegalArgumentException) {
                // The library's message quotes the file, which holds feed addresses.
                throw CorruptionException("not readable: ${e.javaClass.simpleName}")
            }
        if (stored.formatVersion != FORMAT_VERSION) throw CorruptionException("version ${stored.formatVersion}")
        return stored
    }

    override suspend fun writeTo(
        t: T?,
        output: OutputStream,
    ) = output.write(json.encodeToString(serializer, checkNotNull(t)).encodeToByteArray())

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
