// SPDX-FileCopyrightText: 2026 Fabian Stöhr <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.vondor.simplerssfeed.widget

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.vondor.simplerssfeed.ui.DarkColors
import io.github.vondor.simplerssfeed.ui.LightColors
import io.github.vondor.simplerssfeed.ui.fieldFrame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The widget has the app's colours, whose contrast ColorsTest checks, and one label on the wallpaper. */
class WidgetColorsTest {
    @Test
    fun theLightWidgetHasTheAppsColours() = check("values", LightColors)

    @Test
    fun theDarkWidgetHasTheAppsColours() = check("values-night", DarkColors)

    @Test
    fun theSmallWidgetsTitleCanBeReadOnEveryWallpaper() {
        val colors = colors("values")
        val text = colors.getValue("widget_label")
        listOf(Color.White, Color.Black, Color.Gray).forEach { wallpaper ->
            val ground = colors.getValue("widget_label_background").compositeOver(wallpaper)
            val contrast = (text.luminance() + 0.05f) / (ground.luminance() + 0.05f)
            assertTrue("$wallpaper: $contrast", contrast >= 4.5f)
        }
    }

    /** The field lies on the widget, so its frame has another ground on each side. */
    @Test
    fun theSearchFieldAndTheFocusCanBeSeen() =
        listOf("values", "values-night").forEach { folder ->
            val colors = colors(folder)
            listOf("widget_frame", "widget_button").forEach { line ->
                listOf("widget_background", "widget_field").forEach { ground ->
                    val (dark, light) =
                        listOf(line, ground).map { colors.getValue(it).luminance() }.sorted()
                    val contrast = (light + 0.05f) / (dark + 0.05f)
                    assertTrue("$folder, $line on $ground: $contrast", contrast >= 3f)
                }
            }
        }

    private fun check(
        folder: String,
        app: ColorScheme,
    ) {
        val expected =
            mapOf(
                "widget_background" to app.surfaceContainer,
                "widget_field" to app.background,
                "widget_frame" to app.fieldFrame,
                "widget_line" to app.outlineVariant,
                "widget_text" to app.onSurface,
                "widget_text_quiet" to app.onSurfaceVariant,
                "widget_warning" to app.error,
                "widget_button" to app.primary,
            )
        assertEquals(expected, colors(folder).filterKeys { "label" !in it })
    }

    private fun colors(folder: String): Map<String, Color> =
        Regex("""<color name="(\w+)">#(\w+)</color>""")
            .findAll(File("src/main/res/$folder/widget_colors.xml").readText())
            .map { it.destructured }
            .associate { (name, value) -> name to Color(value.padStart(8, 'F').toLong(16)) }
}
