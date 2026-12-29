// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import java.net.IDN
import java.net.MalformedURLException
import java.net.URL

/** The address as it is sent, or null when it is no http or https address. */
internal fun requestUrl(address: String): URL? = webUrl(null, address)

/**
 * Where a redirect leads, or null when it is not followed: no target, or one
 * that is neither http nor https. From https to http is followed, like the
 * widget does.
 */
internal fun redirectTarget(
    from: URL,
    location: String?,
): URL? {
    val target = location?.trim()
    return when {
        target.isNullOrEmpty() -> null

        // URL would drop the last part of the path here.
        target.startsWith("?") -> webUrl(from, from.path + target)

        else -> webUrl(from, target)
    }
}

private fun webUrl(
    base: URL?,
    address: String,
): URL? =
    try {
        @Suppress("DEPRECATION") // URI, the suggested way, refuses addresses that browsers and the widget take.
        val url = URL(base, address)
        if (url.protocol !in setOf("http", "https") || url.host.isEmpty()) {
            null
        } else {
            val host = if (url.host.all { it.code < 128 }) url.host else IDN.toASCII(url.host, IDN.ALLOW_UNASSIGNED)
            val file = if (url.file.startsWith("/")) url.file else "/" + url.file
            @Suppress("DEPRECATION")
            URL(url.protocol, host, url.port, encoded(file))
        }
    } catch (_: MalformedURLException) {
        null
    } catch (_: IllegalArgumentException) {
        // A host name that cannot be written in ASCII.
        null
    }

/** Everything that may not stand in a request line as %XX; what is encoded already stays. */
private fun encoded(file: String): String =
    buildString {
        for (byte in file.toByteArray()) {
            val c = (byte.toInt() and 0xff).toChar()
            if (c in '!'..'~' && c !in "\"<>\\^`{|}") append(c) else append("%%%02X".format(c.code))
        }
    }
