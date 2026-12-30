// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import java.io.IOException
import kotlin.time.Duration

/** Hears how the loading of each feed went. Called from several threads, once per feed. */
fun interface FeedReport {
    /**
     * @param error what went wrong in a program's words, or null. It never holds
     * an address or anything else a server sent; see [errorName].
     */
    fun ended(
        url: String,
        time: Duration,
        error: String?,
    )
}

/**
 * An exception as the names of its classes, the cause last, with the system's
 * error code where there is one, such as "UnknownHostException, GaiException
 * EAI_NODATA". Messages are left out, as most of them name the server.
 */
internal fun errorName(error: Throwable): String =
    generateSequence(error) { it.cause }
        .take(MAX_CAUSES)
        .joinToString { cause ->
            // The build shortens the names of the app's own classes.
            val name = if (cause is CutOffException) "cut off" else cause.javaClass.simpleName
            val code = if (name in WITH_CODE) CODE.find(cause.message.orEmpty())?.groupValues?.get(1) else null
            listOfNotNull(name, code).joinToString(" ")
        }

/** The server hung up in the middle of a feed. */
internal class CutOffException : IOException()

private const val MAX_CAUSES = 5

/** Android's own; their messages are "what failed: CODE (explanation)". */
private val WITH_CODE = setOf("ErrnoException", "GaiException")
private val CODE = Regex("""^\w+ failed: (E[A-Z0-9_]+) \(""")
