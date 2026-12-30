// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal enum class Screen { START, LIST, SETTINGS, LANGUAGE, ABOUT, LICENCE, PRIVACY, LIBRARIES, REFRESH_LOG }

/** @property search opens the list with the keyboard */
internal data class Page(
    val screen: Screen,
    val widgetId: Int = 0,
    val search: Boolean = false,
)

/** The open pages, the visible one last; there is always one. */
internal class Pages private constructor(
    opened: List<Opened>,
) {
    constructor(first: Page?) : this(listOf(Opened(first ?: Page(Screen.START), 0)))

    /** @property key tells two visits of the same page apart */
    data class Opened(
        val page: Page,
        val key: Int,
    )

    private var list by mutableStateOf(opened)
    private val closed = mutableListOf<Int>()
    private var lastKey = opened.maxOf { it.key }

    val current: Opened get() = list.last()
    val canGoBack: Boolean get() = list.size > 1
    val cameFromWidget: Boolean get() = list.first().page.screen != Screen.START

    fun open(page: Page) {
        // A second tap, before the page was drawn, opens nothing twice.
        if (page != current.page) list = list + Opened(page, nextKey())
    }

    fun back() {
        if (!canGoBack) return
        closed += current.key
        list = list.dropLast(1)
    }

    /** Closes everything and shows [page] alone, so that going back leaves the app. */
    fun startWith(page: Page) {
        closed += list.map { it.key }
        list = listOf(Opened(page, nextKey()))
    }

    /** The open pages as plain values, for when Android ends the app or the phone is turned. */
    fun toSave(): ArrayList<Any> =
        list.flatMapTo(ArrayList()) { (page, key) -> listOf(page.screen.name, page.widgetId, page.search, key) }

    /** The keys of the pages closed since the last call, whose state can be forgotten. */
    fun takeClosed(): List<Int> = closed.toList().also { closed.clear() }

    private fun nextKey() = ++lastKey

    companion object {
        /** The pages that [toSave] gave. */
        fun restore(saved: List<*>) =
            Pages(
                saved.chunked(4).map { (screen, widgetId, search, key) ->
                    Opened(Page(Screen.valueOf(screen as String), widgetId as Int, search as Boolean), key as Int)
                },
            )
    }
}
