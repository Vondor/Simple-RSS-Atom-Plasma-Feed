// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color

// The approved screens' colours, which are the ones of Plasma's Breeze theme.
// Where text had less contrast than 4.5:1 it is darker here (ColorsTest):
// quiet text and the blue in light, the text on the blue button in dark.

internal val LightColors: ColorScheme =
    colors(
        base = lightColorScheme(),
        page = Color(0xFFEFF0F1),
        card = Color(0xFFFFFFFF),
        text = Color(0xFF232629),
        quiet = Color(0xFF5C6166),
        blue = Color(0xFF1A6E99),
        onBlue = Color(0xFFFFFFFF),
        warning = Color(0xFFA84E00),
        line = Color(0x1F000000),
    )

internal val DarkColors: ColorScheme =
    colors(
        base = darkColorScheme(),
        page = Color(0xFF1B1E20),
        card = Color(0xFF292C30),
        text = Color(0xFFFCFCFC),
        quiet = Color(0xFFA1A9B1),
        blue = Color(0xFF3DAEE9),
        onBlue = Color(0xFF1B1E20),
        warning = Color(0xFFF67400),
        line = Color(0x1FFFFFFF),
    )

/**
 * @param blue also marks what a keyboard has reached: a ring in it, with one of [onBlue] inside
 * @param line between rows and around buttons, which their text shows as well
 */
private fun colors(
    base: ColorScheme,
    page: Color,
    card: Color,
    text: Color,
    quiet: Color,
    blue: Color,
    onBlue: Color,
    warning: Color,
    line: Color,
) = base.copy(
    primary = blue,
    onPrimary = onBlue,
    secondary = blue,
    onSecondary = onBlue,
    background = page,
    onBackground = text,
    surface = page,
    onSurface = text,
    onSurfaceVariant = quiet,
    surfaceContainer = card,
    surfaceContainerHigh = card,
    error = warning,
    outline = quiet,
    outlineVariant = line,
)

/** Around a line to type in. Nothing else shows where it is, so it needs 3:1; the pictures' line had 1.3:1. */
internal val ColorScheme.fieldFrame: Color
    get() = if (background == LightColors.background) Color(0xFF85898D) else Color(0xFF70757A)

/**
 * Light or dark like the phone. The colours are always these, never the ones
 * Android 12 and newer take from the wallpaper: only so their contrast is certain.
 */
@Composable
internal fun AppTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors) {
        // The usual sign of the focus, a tenth of a shade, is too weak to be seen.
        CompositionLocalProvider(
            LocalRippleThemeConfiguration provides RippleDefaults.InsetFocusRingThemeConfiguration,
            content = content,
        )
    }
