// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.core.net

/** Why a feed gave no articles. The app turns it into text when it shows it. */
sealed interface LoadFailure {
    /** The feed was not there in full when its time was over. */
    data object NoAnswer : LoadFailure

    /** No network, an unknown host, a refused, broken or untrusted connection. */
    data object NoConnection : LoadFailure

    /** Any status but 200; also a redirect that is not followed. */
    data class HttpStatus(
        val code: Int,
    ) : LoadFailure

    /** The address answered with something else, such as a login page. */
    data object NotAFeed : LoadFailure
}
