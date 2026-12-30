// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import io.github.vondor.simplerssfeed.core.feed.FeedParser
import io.github.vondor.simplerssfeed.core.list.FeedResult
import io.github.vondor.simplerssfeed.core.model.Article
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ExecutorService
import java.util.concurrent.SynchronousQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/**
 * Loads feeds side by side. Nothing here writes a log, and no failure holds an
 * address, so none can end up in one.
 *
 * @param timeout for one feed as a whole: looking up the host, every redirect
 * and the last byte. A feed that arrived in time is still read after it.
 * @param report hears about every feed that was not cancelled
 */
class FeedLoader internal constructor(
    private val timeout: Duration,
    private val report: FeedReport = FeedReport { _, _, _ -> },
    private val parse: (text: String, url: String, noTitle: String) -> List<Article>,
) {
    constructor(timeout: Duration = 15.seconds, report: FeedReport = FeedReport { _, _, _ -> }) : this(
        timeout,
        report,
        { text, url, noTitle -> FeedParser.parse(text, url, noTitle) },
    )

    /**
     * One result per address, when the last feed has answered or run out of
     * time. Cancelling ends all connections.
     *
     * @param noTitle the text for an article without a title
     */
    suspend fun load(
        urls: Collection<String>,
        noTitle: String,
    ): Map<String, FeedResult<LoadFailure>> =
        coroutineScope {
            urls
                .distinct()
                .map { url -> async { url to loadOne(url, noTitle) } }
                .awaitAll()
                .toMap()
        }

    private suspend fun loadOne(
        url: String,
        noTitle: String,
    ): FeedResult<LoadFailure> {
        val start = TimeSource.Monotonic.markNow()
        val answer = withTimeoutOrNull(timeout) { fetch(url) }
        val result =
            when (answer) {
                null -> FeedResult.Failed(LoadFailure.NoAnswer)
                is Answer.Failed -> FeedResult.Failed(answer.failure)
                is Answer.Document -> withContext(Dispatchers.Default) { read(answer.text, url, noTitle) }
            }
        report.ended(url, start.elapsedNow(), (answer as? Answer.Failed)?.error)
        return result
    }

    private fun read(
        text: String,
        url: String,
        noTitle: String,
    ): FeedResult<LoadFailure> =
        try {
            val articles = parse(text, url, noTitle)
            if (articles.isNotEmpty() || FeedParser.isFeed(text)) {
                FeedResult.Loaded(articles)
            } else {
                FeedResult.Failed(LoadFailure.NotAFeed)
            }
        } catch (_: Exception) {
            FeedResult.Failed(LoadFailure.NotAFeed)
        } catch (_: Error) {
            // Too little memory or stack for this one; the other feeds go on.
            FeedResult.Failed(LoadFailure.NotAFeed)
        }

    /**
     * Waits for the answer without holding on to the thread that fetches it: a
     * host lookup cannot be interrupted, and must not hold up the other feeds.
     */
    private suspend fun fetch(url: String): Answer =
        suspendCancellableCoroutine { waiting ->
            val request = FeedRequest(timeout)
            waiting.invokeOnCancellation { threads.execute(request::end) }
            threads.execute {
                waiting.resume(request.run(url))
            }
        }

    private companion object {
        /** One thread per feed, as all load at the same time; Dispatchers.IO stops at 64. */
        val threads: ExecutorService =
            ThreadPoolExecutor(0, Int.MAX_VALUE, 5, TimeUnit.SECONDS, SynchronousQueue()) { work ->
                Thread(work, "feed").apply { isDaemon = true }
            }
    }
}
