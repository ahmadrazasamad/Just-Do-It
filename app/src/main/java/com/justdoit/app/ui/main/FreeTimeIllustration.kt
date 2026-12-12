package com.justdoit.app.ui.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import com.justdoit.app.ui.theme.BrandCyan

/** Width and height of the drawing's own coordinates; it's scaled to whatever size it gets. */
private const val W = 240f
private const val H = 170f

/**
 * The empty main screen's picture: a beach umbrella and a deck chair by the sea, under the sun,
 * with two birds. Nothing to do means free time. Drawn in the theme's colours, so it suits both
 * light and dark themes; it's decoration only, so it has no content description.
 */
@Composable
fun FreeTimeIllustration(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val sea = scheme.primaryContainer.copy(alpha = if (dark) 0.8f else 1f)
    val wave = scheme.primary.copy(alpha = 0.35f)
    // Solid (blended with the background), so the sea doesn't show through the sand.
    val sand = Color(0xFFF2D7A6).copy(alpha = if (dark) 0.4f else 0.6f).compositeOver(scheme.background)
    val sun = Color(0xFFFFC94D)
    val canopy = scheme.primary
    val stripe = BrandCyan
    val frame = scheme.onSurfaceVariant
    val bird = scheme.onSurfaceVariant.copy(alpha = 0.7f)

    Canvas(modifier.aspectRatio(W / H)) {
        scale(size.width / W, size.height / H, pivot = Offset.Zero) {
            // Sun with a soft glow, top right.
            val glow = Brush.radialGradient(
                0.5f to sun.copy(alpha = 0.35f),
                1f to sun.copy(alpha = 0f),
                center = Offset(196f, 36f),
                radius = 30f,
            )
            drawCircle(glow, radius = 30f, center = Offset(196f, 36f))
            drawCircle(sun, radius = 15f, center = Offset(196f, 36f))

            // Two birds.
            birds(bird)

            // Sea, then gentle waves, then the sand in front.
            drawRoundRect(sea, topLeft = Offset(20f, 116f), size = Size(200f, 30f), cornerRadius = CornerRadius(14f))
            wave(wave, x = 34f, y = 128f)
            wave(wave, x = 168f, y = 125f)
            drawOval(sand, topLeft = Offset(6f, 134f), size = Size(228f, 32f))

            // Umbrella, leaning a little, its pole in the sand.
            rotate(-8f, pivot = Offset(98f, 152f)) {
                drawLine(frame, Offset(98f, 152f), Offset(98f, 30f), strokeWidth = 3.5f, cap = StrokeCap.Round)
                val shade = canopyPath()
                drawPath(shade, canopy)
                clipPath(shade) {
                    // Cyan stripes on every other panel, fanning out from the top.
                    drawPath(wedge(98f, 4f, 48f, 73f), stripe)
                    drawPath(wedge(98f, 4f, 98f, 123f), stripe)
                }
                drawCircle(frame, radius = 3.5f, center = Offset(98f, 12f))
            }

            // Deck chair facing the sea: the back reclines to the right, the sling sags between.
            drawLine(frame, Offset(162f, 154f), Offset(210f, 92f), strokeWidth = 4f, cap = StrokeCap.Round)
            drawLine(frame, Offset(214f, 154f), Offset(150f, 120f), strokeWidth = 4f, cap = StrokeCap.Round)
            val sling = Path().apply {
                moveTo(208f, 94f)
                quadraticTo(194f, 134f, 152f, 120f)
            }
            drawPath(sling, canopy, style = Stroke(width = 8f, cap = StrokeCap.Round))
            drawPath(sling, stripe, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
        }
    }
}

/** The umbrella's canopy: a dome with a scalloped bottom edge, centred on the pole at x = 98. */
private fun canopyPath() = Path().apply {
    val left = 48f
    val right = 148f
    val rim = 52f
    moveTo(left, rim)
    // Dome: two quarter curves meeting at the top.
    cubicTo(left, 24f, 72f, 10f, 98f, 10f)
    cubicTo(124f, 10f, right, 24f, right, rim)
    // Scallops back along the bottom, each bulging up a little.
    val scallops = 4
    val step = (right - left) / scallops
    var x = right
    repeat(scallops) {
        quadraticTo(x - step / 2, rim - 9f, x - step, rim)
        x -= step
    }
    close()
}

/** A triangle from the top of the umbrella down to [fromX]..[toX] below the rim. */
private fun wedge(topX: Float, topY: Float, fromX: Float, toX: Float) = Path().apply {
    moveTo(topX, topY)
    lineTo(fromX, 70f)
    lineTo(toX, 70f)
    close()
}

private fun DrawScope.wave(color: Color, x: Float, y: Float) {
    val path = Path().apply {
        moveTo(x, y)
        quadraticTo(x + 5f, y - 4f, x + 10f, y)
        quadraticTo(x + 15f, y + 4f, x + 20f, y)
        quadraticTo(x + 25f, y - 4f, x + 30f, y)
    }
    drawPath(path, color, style = Stroke(width = 2.5f, cap = StrokeCap.Round))
}

private fun DrawScope.birds(color: Color) {
    fun bird(x: Float, y: Float, span: Float) = Path().apply {
        moveTo(x - span, y - span * 0.35f)
        quadraticTo(x - span * 0.45f, y - span * 0.6f, x, y)
        quadraticTo(x + span * 0.45f, y - span * 0.6f, x + span, y - span * 0.35f)
    }
    val style = Stroke(width = 2.5f, cap = StrokeCap.Round)
    drawPath(bird(140f, 30f, 8f), color, style = style)
    drawPath(bird(158f, 46f, 6f), color, style = style)
}
