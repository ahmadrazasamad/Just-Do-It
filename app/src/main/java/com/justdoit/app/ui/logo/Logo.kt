package com.justdoit.app.ui.logo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.justdoit.app.ui.theme.JustDoItTheme

/** Parsed logo shapes, built once and shared by every logo on screen. */
internal object LogoShapes {
    val ring: Path by lazy { parse(LogoPaths.RING) }
    val mark: Path by lazy { parse(LogoPaths.MARK) }
    val letters: List<Path> by lazy { LogoPaths.LETTERS.map { parse(it.pathData) } }

    private fun parse(pathData: String): Path = PathParser().parsePathString(pathData).toPath()
}

/**
 * The logo icon (ring + check mark), drawn from the SVG shapes with theme colors.
 * Give it a width or height; it keeps its square shape.
 */
@Composable
fun LogoIcon(modifier: Modifier = Modifier, contentDescription: String? = "JUST DO IT logo") {
    val colors = JustDoItTheme.brandColors
    Canvas(
        modifier
            .aspectRatio(1f)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
    ) {
        scale(size.width / LogoPaths.ICON_SIZE, pivot = Offset.Zero) {
            drawPath(LogoShapes.ring, colors.logoRing)
            drawPath(LogoShapes.mark, colors.logoMark)
        }
    }
}

/**
 * The full logo (icon + "JUST DO IT"), drawn from the SVG shapes with theme colors.
 * Give it a width or height; it keeps the logo's proportions.
 */
@Composable
fun FullLogo(modifier: Modifier = Modifier, contentDescription: String? = "JUST DO IT") {
    val colors = JustDoItTheme.brandColors
    Canvas(
        modifier
            .aspectRatio(LogoPaths.FULL_WIDTH / LogoPaths.HEIGHT)
            .semantics { if (contentDescription != null) this.contentDescription = contentDescription },
    ) {
        scale(size.width / LogoPaths.FULL_WIDTH, pivot = Offset.Zero) {
            drawPath(LogoShapes.ring, colors.logoRing)
            drawPath(LogoShapes.mark, colors.logoMark)
            LogoShapes.letters.forEach { drawPath(it, colors.logoMark) }
        }
    }
}
