// SPDX-FileCopyrightText: 2026 Fabian Drywa <dev@serpentsoftware.de>
// SPDX-License-Identifier: GPL-3.0-or-later

package io.github.vondor.simplerssfeed.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** The app's own line drawings, 24 x 24 with lines of 2, as on the approved screens. */
internal object Icons {
    val Back = lines("Back", "M20 12H5M11 6l-6 6l6 6", mirrored = true)
    val Refresh = lines("Refresh", "M20 11A8 8 0 1 0 18 16.5M20 5v6h-6")
    val Settings =
        lines(
            "Settings",
            "M4 7h10M18 7h2M4 17h2M10 17h10" +
                "M14 7a2 2 0 1 0 4 0a2 2 0 1 0-4 0M6 17a2 2 0 1 0 4 0a2 2 0 1 0-4 0",
        )
    val Search = lines("Search", "M10.5 4a6.5 6.5 0 1 0 0 13a6.5 6.5 0 0 0 0-13M15.5 15.5L20 20")
    val Clear = lines("Clear", "M6 6l12 12M18 6L6 18")
    val Remove = lines("Remove", "M5 7h14M10 7V4h4v3M7 7l1 13h8l1-13")
    val Edit = lines("Edit", "M4 20l1-4L16 5l3 3L8 19zM14 7l3 3")
    val Forward = lines("Forward", "M9 6l6 6l-6 6", mirrored = true)
    val Less = lines("Less", "M7 12h10")
    val More = lines("More", "M7 12h10M12 7v10")

    /** @param mirrored for arrows, which point the other way in right-to-left languages */
    private fun lines(
        name: String,
        path: String,
        mirrored: Boolean = false,
    ): ImageVector =
        ImageVector
            .Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = mirrored)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ).build()
}
