// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.IOException
import java.net.UnknownHostException

class FeedReportTest {
    /** Stand-ins with the names of Android's own classes. */
    private class GaiException(
        message: String,
    ) : RuntimeException(message)

    @Test
    fun anErrorIsNamedWithoutItsMessage() {
        assertEquals("IOException", errorName(IOException("https://secret.example.org/ failed")))
        val android =
            UnknownHostException("Unable to resolve host \"secret.example.org\"")
                .initCause(GaiException("android_getaddrinfo failed: EAI_NODATA (No address associated with hostname)"))
        assertEquals("UnknownHostException, GaiException EAI_NODATA", errorName(android))
        assertEquals("GaiException", errorName(GaiException("secret failed: https://secret.example.org/")))
    }

    @Test
    fun anErrorThatCausesItselfHasAnEnd() {
        val first = IOException("a")
        first.initCause(IllegalStateException("b", first))
        assertEquals(5, errorName(first).split(", ").size)
    }
}
