// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text needs a contrast of 4.5:1, and what shows a control, its state or the focus 3:1 (WCAG 2.2, 1.4.3 and 1.4.11). */
class ColorsTest {
    @Test
    fun textCanBeReadInTheLight() = check(LightColors)

    @Test
    fun textCanBeReadInTheDark() = check(DarkColors)

    private fun check(colors: ColorScheme) {
        listOf(colors.background, colors.surfaceContainer).forEach { ground ->
            check("text", colors.onSurface, ground)
            check("quiet text", colors.onSurfaceVariant, ground)
            check("warning", colors.error, ground)
            check("text button", colors.primary, ground)
        }
        check("blue button", colors.onPrimary, colors.primary)

        check("frame of a field", colors.fieldFrame, colors.background, SHAPE)
        // Two lines side by side: the outer one shows on the page and on a card, the inner one on a blue button.
        listOf(colors.background, colors.surfaceContainer).forEach { check("focus", colors.secondary, it, SHAPE) }
        check("focus on a blue button", colors.onSecondary, colors.primary, SHAPE)
        // The parts of Material's switch and choices.
        check("switch, on", colors.primary, colors.background, SHAPE)
        check("switch, off", colors.outline, colors.background, SHAPE)
        check("knob of the switch, off", colors.outline, colors.surfaceContainerHighest, SHAPE)
    }

    private fun check(
        name: String,
        text: Color,
        ground: Color,
        least: Float = 4.5f,
    ) {
        val (dark, light) = listOf(text.luminance(), ground.luminance()).sorted()
        val contrast = (light + 0.05f) / (dark + 0.05f)
        assertTrue("$name: $contrast", contrast >= least)
    }

    private companion object {
        const val SHAPE = 3f
    }
}
