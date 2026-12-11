package com.justdoit.app.ui.splash

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.justdoit.app.R
import com.justdoit.app.ui.logo.LogoPaths
import com.justdoit.app.ui.logo.LogoShapes
import com.justdoit.app.ui.theme.JustDoItTheme

/** Room around each letter's own layer, in SVG units, so its blur isn't cut off. */
private const val LETTER_PADDING_UNITS = 14f

/** One letter of the logo text with its shape and bounds (SVG units). */
private class SplashLetter(val step: Int, val path: Path, val bounds: Rect)

/**
 * The app splash, drawn over the main screen (which loads underneath it in the meantime).
 *
 * It starts on exactly the picture the system splash ends with (the finished icon, centered on
 * the whole screen at the same size). Once [SplashViewModel.startNanos] is set, the icon slides
 * left into the full logo, the letters of "JUST DO IT" rise into place one after another, and
 * after a short hold everything fades into the main screen. A tap skips straight to the fade.
 */
@Composable
fun AppSplash(state: SplashViewModel, modifier: Modifier = Modifier) {
    val colors = JustDoItTheme.brandColors
    val background = MaterialTheme.colorScheme.background
    val iconSizePx = with(LocalDensity.current) { dimensionResource(R.dimen.splash_logo_icon_size).toPx() }
    val density = LocalDensity.current

    val letters = remember {
        LogoPaths.LETTERS.mapIndexed { i, letter ->
            val path = LogoShapes.letters[i]
            SplashLetter(letter.step, path, path.getBounds())
        }
    }

    // Current frame (30 fps, fractional) and overlay opacity. Read only in draw/layer blocks,
    // so the animation redraws without recomposing.
    var frame by remember { mutableFloatStateOf(SplashTimeline.START_FRAME) }
    var overlayAlpha by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(state.startNanos, state.skipNanos) {
        val start = state.startNanos ?: return@LaunchedEffect
        while (true) {
            val now = withFrameNanos { it }
            frame = SplashTimeline.frameAt(now - start)
            val fadeStart = state.skipNanos ?: (start + SplashTimeline.NANOS_UNTIL_FADE)
            val fade = ((now - fadeStart) / (SplashTimeline.FADE_MILLIS * 1_000_000f)).coerceIn(0f, 1f)
            overlayAlpha = 1f - fade
            if (fade >= 1f) {
                state.finish()
                break
            }
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .graphicsLayer { alpha = overlayAlpha }
            .background(background)
            .pointerInput(Unit) { detectTapGestures { state.skip(System.nanoTime()) } }
            .semantics { contentDescription = "JUST DO IT" },
    ) {
        // Pixels per SVG unit, and the full logo's top-left corner when the centered icon sits
        // in the middle of the whole screen (edge to edge, like the system splash).
        val unit = iconSizePx / LogoPaths.ICON_SIZE
        val logoLeft = constraints.maxWidth / 2f - (LogoPaths.FULL_WIDTH / 2f) * unit
        val logoTop = constraints.maxHeight / 2f - (LogoPaths.HEIGHT / 2f) * unit

        Canvas(Modifier.fillMaxSize()) {
            val shift = SplashTimeline.iconShiftUnits(frame)
            translate(logoLeft + shift * unit, logoTop) {
                scale(unit, pivot = Offset.Zero) {
                    drawPath(LogoShapes.ring, colors.logoRing)
                    drawPath(LogoShapes.mark, colors.logoMark)
                }
            }
        }

        // Each letter gets its own small layer, so it can have its own blur.
        letters.forEach { letter ->
            val layerLeftUnits = letter.bounds.left - LETTER_PADDING_UNITS
            val layerTopUnits = letter.bounds.top - LETTER_PADDING_UNITS
            val widthPx = (letter.bounds.width + 2 * LETTER_PADDING_UNITS) * unit
            val heightPx = (letter.bounds.height + 2 * LETTER_PADDING_UNITS) * unit
            Canvas(
                Modifier
                    .size(with(density) { widthPx.toDp() }, with(density) { heightPx.toDp() })
                    .graphicsLayer {
                        val s = SplashTimeline.letter(letter.step, frame)
                        translationX = logoLeft + layerLeftUnits * unit
                        translationY = logoTop + (layerTopUnits + s.offsetUnits) * unit
                        alpha = s.alpha
                        renderEffect = blurEffect(s.blurUnits * unit)
                    },
            ) {
                translate(-layerLeftUnits * unit, -layerTopUnits * unit) {
                    scale(unit, pivot = Offset.Zero) {
                        drawPath(letter.path, colors.logoMark)
                    }
                }
            }
        }
    }
}

/**
 * A blur with Gaussian sigma [verticalSigmaPx] vertically and half that horizontally, or null
 * if there's nothing to blur. Blur needs Android 12+; older versions show rise and fade only.
 * Android turns a blur "radius" into sigma = 0.57735 × radius + 0.5, so this converts back.
 */
private fun blurEffect(verticalSigmaPx: Float): BlurEffect? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    fun radius(sigma: Float) = ((sigma - 0.5f) / 0.57735f).coerceAtLeast(0f)
    val ry = radius(verticalSigmaPx)
    val rx = radius(verticalSigmaPx / 2f)
    if (ry <= 0f) return null
    return BlurEffect(rx, ry, TileMode.Decal)
}
