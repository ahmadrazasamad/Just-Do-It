package com.justdoit.app.ui.completed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import com.justdoit.app.ui.theme.BrandCyan

/** Width and height of the drawing's own coordinates; it's scaled to whatever size it gets. */
private const val W = 240f
private const val H = 170f

/**
 * The empty Completed screen's picture: a clipboard whose rows are ticked off, waiting for the
 * first finished task, with a few sparkles. Same style as the main screen's and Trash's pictures,
 * in the theme's colours; decoration only, so it has no content description.
 */
@Composable
fun AllDoneIllustration(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val board = scheme.primary
    val tick = BrandCyan
    val paper = if (dark) scheme.surfaceVariant else Color.White
    val frame = scheme.onSurfaceVariant
    val line = frame.copy(alpha = 0.45f)
    val shadow = frame.copy(alpha = if (dark) 0.25f else 0.15f)
    val sun = Color(0xFFFFC94D)

    Canvas(modifier.aspectRatio(W / H)) {
        scale(size.width / W, size.height / H, pivot = Offset.Zero) {
            drawOval(shadow, topLeft = Offset(68f, 148f), size = Size(104f, 12f))

            // The board, its paper and the clip at the top.
            drawRoundRect(board, topLeft = Offset(78f, 26f), size = Size(84f, 126f), cornerRadius = CornerRadius(10f))
            drawRoundRect(paper, topLeft = Offset(86f, 40f), size = Size(68f, 104f), cornerRadius = CornerRadius(6f))
            drawRoundRect(frame, topLeft = Offset(103f, 19f), size = Size(34f, 15f), cornerRadius = CornerRadius(5f))
            drawCircle(board, radius = 3f, center = Offset(120f, 25f))

            // Three rows, each ticked off.
            listOf(64f, 92f, 120f).forEachIndexed { i, y ->
                drawCircle(tick, radius = 8f, center = Offset(100f, y))
                val mark = Path().apply {
                    moveTo(96f, y)
                    lineTo(99f, y + 3.2f)
                    lineTo(104.5f, y - 3.5f)
                }
                drawPath(mark, Color.White, style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
                drawLine(line, Offset(114f, y - 2f), Offset(if (i == 1) 136f else 144f, y - 2f), strokeWidth = 4f, cap = StrokeCap.Round)
                drawLine(line, Offset(114f, y + 5f), Offset(if (i == 2) 128f else 134f, y + 5f), strokeWidth = 3f, cap = StrokeCap.Round)
            }

            sparkle(sun, 188f, 52f, 12f)
            sparkle(tick, 198f, 100f, 7f)
            sparkle(sun, 52f, 104f, 7f)
            sparkle(board.copy(alpha = 0.6f), 58f, 42f, 9f)
            drawCircle(sun.copy(alpha = 0.7f), radius = 2.5f, center = Offset(174f, 80f))
            drawCircle(tick.copy(alpha = 0.7f), radius = 2.5f, center = Offset(64f, 76f))
        }
    }
}

/** A four-pointed star with curved sides, centred on ([x], [y]). */
private fun DrawScope.sparkle(color: Color, x: Float, y: Float, r: Float) {
    val star = Path().apply {
        moveTo(x, y - r)
        quadraticTo(x, y, x + r, y)
        quadraticTo(x, y, x, y + r)
        quadraticTo(x, y, x - r, y)
        quadraticTo(x, y, x, y - r)
        close()
    }
    drawPath(star, color)
    drawPath(star, color, style = Stroke(width = 1f))
}
