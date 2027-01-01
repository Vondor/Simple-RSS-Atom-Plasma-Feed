// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

/**
 * A small web server on this machine that can also misbehave. Also used by the
 * app's tests, so it uses only what the JDK and Android both have.
 */
class TestServer : Closeable {
    /** Writes the whole answer, status line included. */
    fun interface Page {
        fun answer(out: OutputStream)
    }

    private val socket = ServerSocket(0, 200, InetAddress.getByName("127.0.0.1"))
    private val pages = ConcurrentHashMap<String, Page>()
    private val open = ConcurrentHashMap.newKeySet<Socket>()
    private val hungUp = ConcurrentHashMap<String, CountDownLatch>()

    /** Every request as it came: the request line and the headers. */
    val requests = ConcurrentLinkedQueue<List<String>>()

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client =
                    try {
                        socket.accept()
                    } catch (_: IOException) {
                        break
                    }
                thread(isDaemon = true) { serve(client) }
            }
        }
    }

    fun url(path: String) = "http://127.0.0.1:${socket.localPort}$path"

    fun page(
        path: String,
        page: Page,
    ): String {
        hungUp[path] = CountDownLatch(1)
        pages[path] = page
        return url(path)
    }

    fun page(
        path: String,
        body: ByteArray,
        vararg headers: String,
        status: String = "200 OK",
    ): String = page(path) { it.write(head(status, *headers, "Content-Length: ${body.size}") + body) }

    fun page(
        path: String,
        body: String,
        vararg headers: String,
        status: String = "200 OK",
    ): String = page(path, body.toByteArray(), *headers, status = status)

    fun redirect(
        path: String,
        target: String,
        status: String = "302 Found",
    ): String = page(path, "", "Location: $target", status = status)

    /** Takes the request and says nothing. */
    fun silent(path: String): String = page(path) { Thread.sleep(60_000) }

    /** Starts a good answer and then sends one byte per [pause] milliseconds. */
    fun slow(
        path: String,
        body: String,
        pause: Long,
    ): String =
        page(path) { out ->
            out.write(head("200 OK", "Content-Length: ${body.length}"))
            for (byte in body.toByteArray()) {
                out.write(byte.toInt())
                out.flush()
                Thread.sleep(pause)
            }
        }

    /** Whether the other side has closed the connection it asked for [path] with. */
    fun hungUp(
        path: String,
        withinMillis: Long,
    ): Boolean = hungUp.getValue(path).await(withinMillis, TimeUnit.MILLISECONDS)

    override fun close() {
        socket.close()
        open.forEach { it.close() }
    }

    private fun serve(client: Socket) {
        open += client
        try {
            val lines = ArrayList<String>()
            val input = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
            while (true) lines += input.readLine()?.takeIf { it.isNotEmpty() } ?: break
            if (lines.isEmpty()) return
            requests += lines
            val path = lines[0].split(' ')[1]
            thread(isDaemon = true) {
                try {
                    input.read()
                } catch (_: IOException) {
                    // Closed as well.
                } catch (_: OutOfMemoryError) {
                    // See serve: the same memory, so this thread can be the one that gets none.
                }
                hungUp[path]?.countDown()
            }
            val page = pages[path] ?: Page { it.write(head("404 Not Found", "Content-Length: 0")) }
            page.answer(client.getOutputStream())
            client.getOutputStream().flush()
        } catch (_: IOException) {
            // The other side hung up, which some tests want.
        } catch (_: OutOfMemoryError) {
            // On a phone the server shares the app's memory. When endless headers have used it up,
            // the error can hit this thread instead of the app's, and would end the whole test run.
        } finally {
            client.close()
            open -= client
        }
    }

    companion object {
        /** Names the end of the connection, as a server does that was asked for it. */
        fun head(
            status: String,
            vararg headers: String,
        ): ByteArray =
            "HTTP/1.1 $status\r\nConnection: close\r\n${headers.joinToString("") { "$it\r\n" }}\r\n".toByteArray()

        fun gzip(text: String): ByteArray =
            ByteArrayOutputStream()
                .also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }
                .toByteArray()

        /** A feed called [name] with one article per title. */
        fun feed(
            name: String,
            vararg titles: String,
        ): String =
            "<rss><channel><title>$name</title>" +
                titles.joinToString("") {
                    "<item><title>$it</title><link>https://example.org/$name/$it</link>" +
                        "<pubDate>Tue, 17 Nov 2026 10:00:00 GMT</pubDate></item>"
                } + "</channel></rss>"
    }
}
