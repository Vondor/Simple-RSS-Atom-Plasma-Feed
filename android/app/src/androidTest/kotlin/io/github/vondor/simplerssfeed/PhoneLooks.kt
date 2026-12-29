// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed

import android.content.res.Configuration
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import io.github.vondor.simplerssfeed.ui.OpenedApp

/** Dark mode and text size of the phone, for the tests that take pictures. */
enum class PhoneLooks(
    private val night: String,
    private val textSize: String,
) {
    LIGHT("no", "1.0"),
    DARK("yes", "1.0"),
    LARGE_TEXT("no", "2.0"),
    ;

    /** For the names of pictures. */
    override fun toString() = name.lowercase().replace('_', '-')

    /** Changes the phone and waits until the app has noticed. */
    fun set() {
        send()
        val mode = if (this == DARK) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        val end = SystemClock.uptimeMillis() + 20_000
        while (configuration().run {
                uiMode and Configuration.UI_MODE_NIGHT_MASK != mode ||
                    fontScale != textSize.toFloat()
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
    }

    private fun configuration() =
        InstrumentationRegistry
            .getInstrumentation()
            .targetContext.applicationContext.resources.configuration

    companion object {
        fun changeBack() = LIGHT.send()
    }
}
