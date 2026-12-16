package com.justdoit.app.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke

/** A four-pointed star with curved sides, centred on ([x], [y]): the illustrations' sparkles. */
internal fun DrawScope.sparkle(color: Color, x: Float, y: Float, r: Float) {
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
