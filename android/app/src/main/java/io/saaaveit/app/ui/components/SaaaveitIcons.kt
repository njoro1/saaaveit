@file:Suppress("TooManyFunctions", "LargeClass")

package io.saaaveit.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * Stroke icon set — the Compose counterpart of desktop's inline QtQuick.Shapes
 * path table. No SVG plugin, no vector XML assets: every glyph is an
 * [ImageVector] built from paths with a 2 px round stroke, so it stays crisp at
 * every density and inherits `LocalContentColor` through `Icon`'s tint.
 *
 * Icons are never the sole carrier of meaning: callers must supply an icon-only
 * button with a `contentDescription`, and status always adds a word (StatusMark).
 */
object SaaaveitIcons {
    val Play: ImageVector get() =
        strokeIcon(
            "play",
            path {
                moveTo(8f, 5f)
                lineTo(19f, 12f)
                lineTo(8f, 19f)
                close()
            },
        )

    val Stop: ImageVector get() =
        strokeIcon(
            "stop",
            path {
                addRect(6f, 6f, 18f, 18f)
            },
        )

    val Search: ImageVector get() =
        strokeIcon(
            "search",
            path { addOval(4f, 4f, 16f, 16f) },
            path {
                moveTo(16f, 16f)
                lineTo(21f, 21f)
            },
        )

    val Sun: ImageVector get() =
        strokeIcon(
            "sun",
            path { addOval(7f, 7f, 17f, 17f) },
            path {
                moveTo(12f, 2f)
                lineTo(12f, 4f)
                moveTo(12f, 20f)
                lineTo(12f, 22f)
                moveTo(2f, 12f)
                lineTo(4f, 12f)
                moveTo(20f, 12f)
                lineTo(22f, 12f)
                moveTo(5f, 5f)
                lineTo(6.5f, 6.5f)
                moveTo(17.5f, 17.5f)
                lineTo(19f, 19f)
                moveTo(19f, 5f)
                lineTo(17.5f, 6.5f)
                moveTo(6.5f, 17.5f)
                lineTo(5f, 19f)
            },
        )

    val Moon: ImageVector get() =
        strokeIcon(
            "moon",
            path {
                moveTo(20f, 15f)
                curveTo(15f, 17f, 9f, 14f, 8f, 8f)
                curveTo(4f, 10f, 3f, 14f, 5f, 18f)
                curveTo(9f, 22f, 16f, 20f, 20f, 15f)
                close()
            },
        )

    val Folder: ImageVector get() =
        strokeIcon(
            "folder",
            path {
                moveTo(3f, 7f)
                lineTo(9f, 7f)
                lineTo(11f, 9f)
                lineTo(21f, 9f)
                lineTo(21f, 18f)
                lineTo(3f, 18f)
                close()
            },
        )

    val File: ImageVector get() =
        strokeIcon(
            "file",
            path {
                moveTo(6f, 3f)
                lineTo(15f, 3f)
                lineTo(18f, 6f)
                lineTo(18f, 21f)
                lineTo(6f, 21f)
                close()
            },
            path {
                moveTo(15f, 3f)
                lineTo(15f, 6f)
                lineTo(18f, 6f)
            },
        )

    val Film: ImageVector get() =
        strokeIcon(
            "film",
            path { addRect(3f, 4f, 21f, 20f) },
            path {
                moveTo(8f, 4f)
                lineTo(8f, 20f)
                moveTo(16f, 4f)
                lineTo(16f, 20f)
                moveTo(3f, 12f)
                lineTo(21f, 12f)
            },
        )

    val Download: ImageVector get() =
        strokeIcon(
            "download",
            path {
                moveTo(12f, 3f)
                lineTo(12f, 16f)
                moveTo(7f, 11f)
                lineTo(12f, 16f)
                lineTo(17f, 11f)
                moveTo(4f, 20f)
                lineTo(20f, 20f)
            },
        )

    val Upload: ImageVector get() =
        strokeIcon(
            "upload",
            path {
                moveTo(12f, 16f)
                lineTo(12f, 3f)
                moveTo(7f, 8f)
                lineTo(12f, 3f)
                lineTo(17f, 8f)
                moveTo(4f, 20f)
                lineTo(20f, 20f)
            },
        )

    val History: ImageVector get() =
        strokeIcon(
            "history",
            path { addOval(4f, 4f, 20f, 20f) },
            path {
                moveTo(12f, 8f)
                lineTo(12f, 12f)
                lineTo(15f, 14f)
            },
            path {
                moveTo(4f, 8f)
                lineTo(4f, 4f)
                lineTo(8f, 4f)
            },
        )

    val Settings: ImageVector get() =
        strokeIcon(
            "settings",
            path { addOval(8f, 8f, 16f, 16f) },
            path {
                for (i in 0 until 8) {
                    val angle = i * Math.PI / 4
                    val x1 = 12f + 5f * cos(angle).toFloat()
                    val y1 = 12f + 5f * sin(angle).toFloat()
                    val x2 = 12f + 8f * cos(angle).toFloat()
                    val y2 = 12f + 8f * sin(angle).toFloat()
                    moveTo(x1, y1)
                    lineTo(x2, y2)
                }
            },
        )

    val Copy: ImageVector get() =
        strokeIcon(
            "copy",
            path { addRect(8f, 8f, 20f, 20f) },
            path { addRect(4f, 4f, 16f, 16f) },
        )

    val Paste: ImageVector get() =
        strokeIcon(
            "paste",
            path { addRect(5f, 4f, 19f, 21f) },
            path { addRect(9f, 2f, 15f, 6f) },
            path {
                moveTo(8f, 11f)
                lineTo(16f, 11f)
                moveTo(8f, 15f)
                lineTo(13f, 15f)
            },
        )

    val External: ImageVector get() =
        strokeIcon(
            "external",
            path {
                moveTo(4f, 4f)
                lineTo(14f, 4f)
                lineTo(14f, 14f)
                lineTo(4f, 14f)
                close()
            },
            path {
                moveTo(13f, 11f)
                lineTo(20f, 4f)
            },
            path {
                moveTo(14f, 4f)
                lineTo(20f, 4f)
                lineTo(20f, 10f)
            },
        )

    val Keyboard: ImageVector get() =
        strokeIcon(
            "keyboard",
            path { addRect(2f, 6f, 22f, 18f) },
            path {
                for (x in listOf(6f, 10f, 14f, 18f)) {
                    addOval(x - 0.6f, 10f, x + 0.6f, 11.2f)
                }
                moveTo(6f, 14f)
                lineTo(18f, 14f)
            },
        )

    val Check: ImageVector get() =
        strokeIcon(
            "check",
            path {
                moveTo(4f, 12f)
                lineTo(9f, 17f)
                lineTo(20f, 6f)
            },
        )

    val X: ImageVector get() =
        strokeIcon(
            "x",
            path {
                moveTo(5f, 5f)
                lineTo(19f, 19f)
                moveTo(19f, 5f)
                lineTo(5f, 19f)
            },
        )

    val Alert: ImageVector get() =
        strokeIcon(
            "alert",
            path {
                moveTo(12f, 3f)
                lineTo(22f, 20f)
                lineTo(2f, 20f)
                close()
            },
            path {
                moveTo(12f, 9f)
                lineTo(12f, 14f)
                moveTo(11.4f, 16.4f)
                lineTo(12.6f, 16.4f)
            },
        )

    val Info: ImageVector get() =
        strokeIcon(
            "info",
            path { addOval(3f, 3f, 21f, 21f) },
            path {
                moveTo(12f, 11f)
                lineTo(12f, 17f)
                moveTo(11.4f, 7.4f)
                lineTo(12.6f, 7.4f)
            },
        )

    val Clock: ImageVector get() =
        strokeIcon(
            "clock",
            path { addOval(3f, 3f, 21f, 21f) },
            path {
                moveTo(12f, 7f)
                lineTo(12f, 12f)
                lineTo(16f, 14f)
            },
        )

    val Globe: ImageVector get() =
        strokeIcon(
            "globe",
            path { addOval(3f, 3f, 21f, 21f) },
            path {
                moveTo(3f, 12f)
                lineTo(21f, 12f)
                moveTo(12f, 3f)
                curveTo(6f, 7f, 6f, 17f, 12f, 21f)
                curveTo(18f, 17f, 18f, 7f, 12f, 3f)
            },
        )

    val Link: ImageVector get() =
        strokeIcon(
            "link",
            path {
                moveTo(10f, 8f)
                lineTo(8f, 8f)
                quadTo(4f, 8f, 4f, 12f)
                quadTo(4f, 16f, 8f, 16f)
                lineTo(10f, 16f)
            },
            path {
                moveTo(14f, 8f)
                lineTo(16f, 8f)
                quadTo(20f, 8f, 20f, 12f)
                quadTo(20f, 16f, 16f, 16f)
                lineTo(14f, 16f)
            },
            path {
                moveTo(8f, 12f)
                lineTo(16f, 12f)
            },
        )

    val Sparkle: ImageVector get() =
        strokeIcon(
            "sparkle",
            path {
                moveTo(12f, 2f)
                lineTo(14f, 10f)
                lineTo(22f, 12f)
                lineTo(14f, 14f)
                lineTo(12f, 22f)
                lineTo(10f, 14f)
                lineTo(2f, 12f)
                lineTo(10f, 10f)
                close()
            },
        )

    val Zap: ImageVector get() =
        strokeIcon(
            "zap",
            path {
                moveTo(13f, 2f)
                lineTo(5f, 13f)
                lineTo(11f, 13f)
                lineTo(9f, 22f)
                lineTo(19f, 10f)
                lineTo(13f, 10f)
                close()
            },
        )

    val Wave: ImageVector get() =
        strokeIcon(
            "wave",
            path {
                moveTo(2f, 12f)
                curveTo(6f, 4f, 10f, 20f, 14f, 12f)
                curveTo(18f, 4f, 22f, 20f, 22f, 12f)
            },
        )

    val Refresh: ImageVector get() =
        strokeIcon(
            "refresh",
            path {
                moveTo(20f, 7f)
                lineTo(20f, 12f)
                lineTo(15f, 12f)
            },
            path {
                moveTo(4f, 17f)
                quadTo(4f, 20f, 8f, 20f)
                quadTo(18f, 20f, 20f, 12f)
                quadTo(19f, 6f, 12f, 5f)
                quadTo(6f, 5f, 4f, 10f)
            },
        )

    val Filter: ImageVector get() =
        strokeIcon(
            "filter",
            path {
                moveTo(3f, 5f)
                lineTo(21f, 5f)
                lineTo(14f, 13f)
                lineTo(14f, 19f)
                lineTo(10f, 21f)
                lineTo(10f, 13f)
                close()
            },
        )

    val Eye: ImageVector get() =
        strokeIcon(
            "eye",
            path {
                moveTo(2f, 12f)
                quadTo(12f, 3f, 22f, 12f)
                quadTo(12f, 21f, 2f, 12f)
            },
            path { addOval(9f, 9f, 15f, 15f) },
        )

    val Save: ImageVector get() =
        strokeIcon(
            "save",
            path { addRect(4f, 4f, 20f, 20f) },
            path {
                moveTo(8f, 4f)
                lineTo(8f, 10f)
                lineTo(16f, 10f)
                lineTo(16f, 4f)
                addRect(7f, 13f, 17f, 20f)
            },
        )

    val Plus: ImageVector get() =
        strokeIcon(
            "plus",
            path {
                moveTo(12f, 4f)
                lineTo(12f, 20f)
                moveTo(4f, 12f)
                lineTo(20f, 12f)
            },
        )

    val Minus: ImageVector get() =
        strokeIcon(
            "minus",
            path {
                moveTo(4f, 12f)
                lineTo(20f, 12f)
            },
        )

    val More: ImageVector get() =
        strokeIcon(
            "more",
            path {
                addOval(5f, 11f, 7f, 13f)
                addOval(11f, 11f, 13f, 13f)
                addOval(17f, 11f, 19f, 13f)
            },
        )

    val Enter: ImageVector get() =
        strokeIcon(
            "enter",
            path {
                moveTo(20f, 4f)
                lineTo(20f, 11f)
                lineTo(8f, 11f)
                moveTo(12f, 7f)
                lineTo(8f, 11f)
                lineTo(12f, 15f)
                moveTo(4f, 20f)
                lineTo(20f, 20f)
            },
        )

    val Arrow: ImageVector get() =
        strokeIcon(
            "arrow",
            path {
                moveTo(4f, 12f)
                lineTo(20f, 12f)
                moveTo(14f, 6f)
                lineTo(20f, 12f)
                lineTo(14f, 18f)
            },
        )

    val Undo: ImageVector get() =
        strokeIcon(
            "undo",
            path {
                moveTo(8f, 8f)
                lineTo(4f, 12f)
                lineTo(8f, 16f)
                moveTo(4f, 12f)
                quadTo(12f, 21f, 20f, 12f)
            },
        )

    val Split: ImageVector get() =
        strokeIcon(
            "split",
            path {
                moveTo(4f, 12f)
                lineTo(11f, 12f)
                moveTo(11f, 12f)
                lineTo(4f, 5f)
                moveTo(11f, 12f)
                lineTo(4f, 19f)
                moveTo(20f, 4f)
                lineTo(20f, 20f)
            },
        )

    val Tune: ImageVector get() =
        strokeIcon(
            "tune",
            path {
                moveTo(6f, 4f)
                lineTo(6f, 20f)
                moveTo(12f, 4f)
                lineTo(12f, 20f)
                moveTo(18f, 4f)
                lineTo(18f, 20f)
                addOval(4f, 8f, 8f, 10f)
                addOval(10f, 14f, 14f, 16f)
                addOval(16f, 6f, 20f, 8f)
            },
        )

    val Bookmark: ImageVector get() =
        strokeIcon(
            "bookmark",
            path {
                moveTo(6f, 3f)
                lineTo(18f, 3f)
                lineTo(18f, 21f)
                lineTo(12f, 16f)
                lineTo(6f, 21f)
                close()
            },
        )

    val Scissors: ImageVector get() =
        strokeIcon(
            "scissors",
            path {
                addOval(5f, 16f, 9f, 20f)
                addOval(15f, 16f, 19f, 20f)
            },
            path {
                moveTo(7f, 16f)
                lineTo(19f, 4f)
                moveTo(17f, 16f)
                lineTo(5f, 4f)
            },
        )

    val Layers: ImageVector get() =
        strokeIcon(
            "layers",
            path {
                moveTo(12f, 3f)
                lineTo(21f, 8f)
                lineTo(12f, 13f)
                lineTo(3f, 8f)
                close()
                moveTo(3f, 13f)
                lineTo(12f, 18f)
                lineTo(21f, 13f)
                moveTo(3f, 17f)
                lineTo(12f, 22f)
                lineTo(21f, 17f)
            },
        )

    val Cpu: ImageVector get() =
        strokeIcon(
            "cpu",
            path { addRect(7f, 7f, 17f, 17f) },
            path { addRect(10f, 10f, 14f, 14f) },
            path {
                moveTo(12f, 2f)
                lineTo(12f, 7f)
                moveTo(12f, 17f)
                lineTo(12f, 22f)
                moveTo(2f, 12f)
                lineTo(7f, 12f)
                moveTo(17f, 12f)
                lineTo(22f, 12f)
                moveTo(5f, 5f)
                lineTo(7f, 7f)
                moveTo(17f, 17f)
                lineTo(19f, 19f)
                moveTo(19f, 5f)
                lineTo(17f, 7f)
                moveTo(7f, 17f)
                lineTo(5f, 19f)
            },
        )

    val Shield: ImageVector get() =
        strokeIcon(
            "shield",
            path {
                moveTo(12f, 3f)
                lineTo(20f, 6f)
                lineTo(20f, 12f)
                quadTo(20f, 18f, 12f, 21f)
                quadTo(4f, 18f, 4f, 12f)
                lineTo(4f, 6f)
                close()
            },
        )

    val List: ImageVector get() =
        strokeIcon(
            "list",
            path {
                moveTo(9f, 6f)
                lineTo(21f, 6f)
                moveTo(9f, 12f)
                lineTo(21f, 12f)
                moveTo(9f, 18f)
                lineTo(21f, 18f)
                moveTo(4f, 6f)
                lineTo(4.01f, 6f)
                moveTo(4f, 12f)
                lineTo(4.01f, 12f)
                moveTo(4f, 18f)
                lineTo(4.01f, 18f)
            },
        )

    val Terminal: ImageVector get() =
        strokeIcon(
            "terminal",
            path { addRect(3f, 4f, 21f, 20f) },
            path {
                moveTo(7f, 9f)
                lineTo(11f, 12f)
                lineTo(7f, 15f)
                moveTo(13f, 16f)
                lineTo(18f, 16f)
            },
        )

    val Gauges: ImageVector get() =
        strokeIcon(
            "gauges",
            path { addOval(3f, 3f, 21f, 21f) },
            path {
                moveTo(12f, 12f)
                lineTo(17f, 7f)
                moveTo(6f, 17f)
                lineTo(9f, 14f)
                moveTo(12f, 4f)
                lineTo(12f, 6f)
            },
        )
}

/** Build vector path nodes directly — ImageVector.Builder.addPath takes nodes. */
private fun path(build: PathBuilder.() -> Unit): List<PathNode> = PathBuilder().apply(build).nodes

/** Rectangle as four lines; PathBuilder has no addRect helper of its own. */
private fun PathBuilder.addRect(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
) {
    moveTo(left, top)
    lineTo(right, top)
    lineTo(right, bottom)
    lineTo(left, bottom)
    close()
}

/** Ellipse as four cubic arcs (k = 0.5523), matching the old Path.addOval. */
private fun PathBuilder.addOval(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
) {
    val cx = (left + right) / 2f
    val cy = (top + bottom) / 2f
    val rx = (right - left) / 2f
    val ry = (bottom - top) / 2f
    val kx = rx * 0.5523f
    val ky = ry * 0.5523f
    moveTo(cx + rx, cy)
    curveTo(cx + rx, cy + ky, cx + kx, cy + ry, cx, cy + ry)
    curveTo(cx - kx, cy + ry, cx - rx, cy + ky, cx - rx, cy)
    curveTo(cx - rx, cy - ky, cx - kx, cy - ry, cx, cy - ry)
    curveTo(cx + kx, cy - ry, cx + rx, cy - ky, cx + rx, cy)
    close()
}

private fun strokeIcon(
    name: String,
    vararg paths: List<PathNode>,
): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        paths.forEach { p ->
            addPath(
                pathData = p,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
    }.build()
