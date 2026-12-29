// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.input

import io.github.vondor.simplerssfeed.core.hasAsciiIgnoreCase
import io.github.vondor.simplerssfeed.core.isAsciiDigit
import io.github.vondor.simplerssfeed.core.isAsciiLetter
import io.github.vondor.simplerssfeed.core.isJsSpace
import io.github.vondor.simplerssfeed.core.jsTrim

/**
 * The address to store for what was typed as a feed address, or null when it is
 * no web address. Without a scheme, https:// is put in front, and then the host
 * needs a dot, so a half-typed "kde" is not taken.
 */
fun normalizeFeedUrl(typed: String): String? {
    var url = typed.jsTrim()
    if (!hasScheme(url)) {
        val host = url.substring(0, url.indexOfAny(charArrayOf('/', '?', '#')).let { if (it < 0) url.length else it })
        if ('.' !in host) return null
        url = "https://$url"
    }
    return if (isWebAddress(url)) url else null
}

private fun hasScheme(url: String): Boolean {
    val end = url.indexOf("://")
    return end > 0 && isAsciiLetter(url[0]) &&
        (1 until end).all { isAsciiLetter(url[it]) || isAsciiDigit(url[it]) || url[it] in "+.-" }
}

/** http or https, a host or an IPv6 address in brackets, an optional port, and no spaces. */
private fun isWebAddress(url: String): Boolean {
    val hostStart =
        when {
            url.hasAsciiIgnoreCase("http://", 0) -> 7
            url.hasAsciiIgnoreCase("https://", 0) -> 8
            else -> return false
        }
    var at = hostStart
    if (url.getOrNull(at) == '[') {
        at = url.indexOf(']', at) + 1
        if (at < hostStart + 3) return false
        if (!(hostStart + 1 until at - 1).all { isAddressChar(url[it]) }) return false
    } else {
        while (at < url.length && !isJsSpace(url[at]) && url[at] !in "/?#:@[]") at++
        if (at == hostStart) return false
    }
    if (url.getOrNull(at) == ':') {
        val port = at + 1
        at = port
        while (at < url.length && isAsciiDigit(url[at])) at++
        if (at - port !in 1..5) return false
    }
    return at == url.length || (url[at] in "/?#" && (at until url.length).none { isJsSpace(url[it]) })
}

private fun isAddressChar(c: Char): Boolean = isAsciiDigit(c) || c in 'a'..'f' || c in 'A'..'F' || c == ':' || c == '.'
