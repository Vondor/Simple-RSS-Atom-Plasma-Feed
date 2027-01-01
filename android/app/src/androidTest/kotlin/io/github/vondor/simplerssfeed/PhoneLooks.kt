// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed

import android.content.res.Configuration
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.ui.OpenedApp

/** Dark mode, text size and width of the phone, for the tests that take pictures. */
enum class PhoneLooks(
    private val night: String,
    private val textSize: String,
) {
    LIGHT("no", "1.0"),
    DARK("yes", "1.0"),
    LARGE_TEXT("no", "2.0"),

    /** On the narrowest phones Android runs on, 320 dp. */
    LARGE_TEXT_NARROW("no", "2.0"),
    ;

    val isTextLarge: Boolean get() = textSize != "1.0"

    /** For the names of pictures. */
    override fun toString() = name.lowercase().replace('_', '-')

    /** Changes the phone and waits until the app has noticed. */
    fun set() {
        send()
        val mode = if (this == DARK) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        val end = SystemClock.uptimeMillis() + 20_000
        while (configuration().run {
                uiMode and Configuration.UI_MODE_NIGHT_MASK != mode ||
                    fontScale != textSize.toFloat() ||
                    densityDpi != dotsPerInch()
            }
        ) {
            check(SystemClock.uptimeMillis() < end) { "the phone did not change to $this: ${configuration()}" }
            SystemClock.sleep(100)
        }
        // The system draws itself anew too, and may build a window that opens meanwhile a second time.
        InstrumentationRegistry.getInstrumentation().uiAutomation.waitForIdle(1_500, 60_000)
    }

    private fun send() {
        OpenedApp.shell("cmd uimode night $night")
        OpenedApp.shell("settings put system font_scale $textSize")
        OpenedApp.shell(if (this == LARGE_TEXT_NARROW) "wm density ${dotsPerInch()}" else "wm density reset")
    }

    /** Android has no command for a width in dp, but at 160 dots per inch one dp is one dot. */
    private fun dotsPerInch(): Int =
        if (this == LARGE_TEXT_NARROW) {
            physical("size").split('x').minOf { it.toInt() } * 160 / 320
        } else {
            physical("density").toInt()
        }

    /** From an answer like "Physical size: 1080x2400"; a line about a changed one may follow. */
    private fun physical(what: String) =
        OpenedApp
            .shell("wm $what")
            .lines()[0]
            .substringAfter(": ")
            .trim()

    private fun configuration() =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext.applicationContext.resources.configuration

    companion object {
        fun changeBack() = LIGHT.set()
    }
}
