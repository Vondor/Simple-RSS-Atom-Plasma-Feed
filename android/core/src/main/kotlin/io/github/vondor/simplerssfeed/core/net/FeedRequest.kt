// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import io.github.vondor.simplerssfeed.core.feed.FeedParser
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.zip.GZIPInputStream
import kotlin.time.Duration
import kotlin.time.TimeSource

internal sealed interface Answer {
    class Document(
        val text: String,
    ) : Answer

    class Failed(
        val failure: LoadFailure,
        /** For a [FeedReport]. */
        val error: String? = null,
    ) : Answer
}

/** One feed's way from its address to its text. [run] blocks; [end] may come from any thread. */
internal class FeedRequest(
    timeout: Duration,
) {
    private val deadline = TimeSource.Monotonic.markNow() + timeout
    private val lock = Any()
    private var ended = false
    private var current: HttpURLConnection? = null

    fun run(address: String): Answer =
        try {
            follow(address)
        } catch (error: SocketTimeoutException) {
            // The connection's own limit can end a moment before the loader's.
            Answer.Failed(LoadFailure.NoAnswer, errorName(error))
        } catch (error: IOException) {
            Answer.Failed(LoadFailure.NoConnection, errorName(error))
        } catch (error: RuntimeException) {
            // Android's own HTTP code throws these for some odd addresses and answers.
            Answer.Failed(LoadFailure.NoConnection, errorName(error))
        } catch (error: Error) {
            // Too little memory, for example for a server's endless headers; the other feeds go on.
            Answer.Failed(LoadFailure.NoConnection, errorName(error))
        }

    /** Closes the connection; a [run] that is still going stops soon after. */
    fun end() {
        val open =
            synchronized(lock) {
                ended = true
                current
            }
        open?.disconnect()
    }

    private fun follow(address: String): Answer {
        var url = requestUrl(address) ?: return Answer.Failed(LoadFailure.NoConnection, "not an address")
        var redirects = 0
        while (true) {
            val connection = open(url)
            try {
                connection.connect()
                // An end() while connecting found nothing to close yet.
                stopIfEnded()
                val status = connection.responseCode
                if (status == HttpURLConnection.HTTP_OK) return Answer.Document(text(connection))
                if (status < 0) return Answer.Failed(LoadFailure.NoConnection, "no HTTP answer")
                val target =
                    if (status in
                        REDIRECTS
                    ) {
                        redirectTarget(url, connection.getHeaderField("Location"))
                    } else {
                        null
                    }
                if (target == null || redirects == MAX_REDIRECTS) return Answer.Failed(LoadFailure.HttpStatus(status))
                redirects++
                url = target
            } finally {
                connection.disconnect()
            }
        }
    }

    private fun open(url: URL): HttpURLConnection {
        val connection = url.openConnection() as HttpURLConnection
        // Followed here, because Android's own way never goes from http to https.
        connection.instanceFollowRedirects = false
        // 0 would mean to wait forever.
        val left = (-deadline.elapsedNow()).inWholeMilliseconds.coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        connection.connectTimeout = left
        connection.readTimeout = left
        // Android would name the phone's model and version here.
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; SimpleRSSFeed)")
        connection.setRequestProperty("Accept", "*/*")
        // Asked for here, so that unpacking is the same on every Android version.
        connection.setRequestProperty("Accept-Encoding", "gzip")
        connection.setRequestProperty("Connection", "close")
        synchronized(lock) {
            stopIfEnded()
            current = connection
        }
        return connection
    }

    private fun text(connection: HttpURLConnection): String {
        val packed = connection.contentEncoding?.trim()?.lowercase() in GZIP
        val body = Body(connection.inputStream, connection.contentLengthLong)
        val reader = FeedCharset.reader(if (packed) GZIPInputStream(body) else body, connection.contentType)
        val text = StringBuilder()
        val part = CharArray(8192)
        while (text.length < FeedParser.MAX_FEED_CHARS) {
            val count = reader.read(part, 0, minOf(part.size, FeedParser.MAX_FEED_CHARS - text.length))
            if (count < 0) break
            text.append(part, 0, count)
        }
        return text.toString()
    }

    /**
     * The bytes as they come in. Stops when the request is ended, and when the
     * server hangs up before the [length] it named (-1: none), which the JDK
     * passes over: half a feed must not replace a whole one.
     */
    private inner class Body(
        input: InputStream,
        private val length: Long,
    ) : FilterInputStream(input) {
        private var received = 0L

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(
            into: ByteArray,
            offset: Int,
            size: Int,
        ): Int {
            stopIfEnded()
            val count = super.read(into, offset, size)
            if (count > 0) received += count
            if (count < 0 && received < length) throw CutOffException()
            return count
        }
    }

    private fun stopIfEnded() {
        if (synchronized(lock) { ended }) throw IOException("ended")
    }

    private companion object {
        /** As many as the widget follows (Qt's XMLHttpRequest). */
        const val MAX_REDIRECTS = 14
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
        val GZIP = setOf("gzip", "x-gzip")
    }
}
