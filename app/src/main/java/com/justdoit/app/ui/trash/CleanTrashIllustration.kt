package com.justdoit.app.ui.trash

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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import com.justdoit.app.ui.theme.BrandCyan

/** Width and height of the drawing's own coordinates; it's scaled to whatever size it gets. */
private const val W = 240f
private const val H = 170f

/**
 * The empty Trash's picture: a clean, empty bin with its lid open and a few sparkles around it.
 * Same style as the main screen's beach picture, in the theme's colours, so it suits both light
 * and dark themes; it's decoration only, so it has no content description.
 */
@Composable
fun CleanTrashIllustration(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val body = scheme.primary
    val rib = BrandCyan
    val inside = scheme.primaryContainer
    val frame = scheme.onSurfaceVariant
    val shadow = scheme.onSurfaceVariant.copy(alpha = if (dark) 0.25f else 0.15f)
    val sun = Color(0xFFFFC94D)

    Canvas(modifier.aspectRatio(W / H)) {
        scale(size.width / W, size.height / H, pivot = Offset.Zero) {
            // Shadow on the floor.
            drawOval(shadow, topLeft = Offset(62f, 146f), size = Size(116f, 14f))

            // The bin: a tapered body, its dark opening at the top, and cyan ribs.
            val bin = Path().apply {
                moveTo(80f, 72f)
                lineTo(160f, 72f)
                lineTo(151f, 148f)
                quadraticTo(150f, 154f, 144f, 154f)
                lineTo(96f, 154f)
                quadraticTo(90f, 154f, 89f, 148f)
                close()
            }
            drawPath(bin, body)
            drawOval(inside, topLeft = Offset(80f, 66f), size = Size(80f, 12f))
            listOf(Pair(100f, 102f), Pair(120f, 120f), Pair(140f, 138f)).forEach { (top, bottom) ->
                drawLine(rib, Offset(top, 88f), Offset(bottom, 140f), strokeWidth = 4f, cap = StrokeCap.Round)
            }

            // The lid, lifted open on its left hinge, with its handle.
            rotate(-24f, pivot = Offset(78f, 66f)) {
                drawRoundRect(body, topLeft = Offset(76f, 56f), size = Size(88f, 10f), cornerRadius = CornerRadius(5f))
                drawRoundRect(frame, topLeft = Offset(108f, 48f), size = Size(24f, 8f), cornerRadius = CornerRadius(4f))
            }

            // Sparkles: it's clean.
            sparkle(sun, 186f, 56f, 12f)
            sparkle(rib, 200f, 96f, 7f)
            sparkle(sun, 50f, 108f, 7f)
            sparkle(body.copy(alpha = 0.6f), 58f, 40f, 9f)
            drawCircle(sun.copy(alpha = 0.7f), radius = 2.5f, center = Offset(172f, 82f))
            drawCircle(rib.copy(alpha = 0.7f), radius = 2.5f, center = Offset(64f, 78f))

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
