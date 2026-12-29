// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** Text needs a contrast of 4.5:1 (WCAG 2.2, 1.4.3). */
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
    }

    private fun check(
        name: String,
        text: Color,
        ground: Color,
    ) {
        val (dark, light) = listOf(text.luminance(), ground.luminance()).sorted()
        val contrast = (light + 0.05f) / (dark + 0.05f)
        assertTrue("$name: $contrast", contrast >= 4.5f)
    }
}
