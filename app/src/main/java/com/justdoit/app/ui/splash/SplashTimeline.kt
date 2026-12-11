package com.justdoit.app.ui.splash

import kotlin.math.floor
import kotlin.math.pow

/**
 * Timing of the app splash (the Compose part), measured from Logo Animation.mp4.
 * See docs/splash-reference/splash-timing.md. "Frame" means a 30 fps frame and may be
 * fractional; values between listed frames are interpolated linearly.
 *
 * Frames 0-45 are the system splash (ring, then tick). The app splash takes over at frame 45
 * with the identical picture: the finished icon, centered.
 */
object SplashTimeline {
    const val FPS = 30f

    /** The app splash starts where the system splash icon animation ends. */
    const val START_FRAME = 45f

    /** The icon slides left into its place in the full logo (ease-in-out cubic). */
    const val SLIDE_START_FRAME = 48f
    const val SLIDE_FRAMES = 18f

    /** How far the centered icon is right of its place in the full logo, in SVG units. */
    const val CENTERED_ICON_SHIFT_UNITS = 82.6f

    /** Letter with step 0 (J) starts here, the others one frame apart. */
    const val LETTER_BASE_FRAME = 62f

    /** Hold until about 0.7 s after the last letter has landed (frame 79), then fade. */
    const val FADE_START_FRAME = 101f
    const val FADE_MILLIS = 350L

    // Per-letter curve, by frames since that letter's start (x = 0..8, then at rest).
    private val LETTER_OFFSET_UNITS = floatArrayOf(46f, 24f, 19.2f, 12.6f, 7.9f, 4.2f, 1.9f, 0.4f, 0f)
    private val LETTER_ALPHA = floatArrayOf(0.12f, 0.60f, 0.78f, 0.82f, 0.89f, 0.95f, 0.97f, 0.99f, 1f)
    private val LETTER_BLUR_UNITS = floatArrayOf(4f, 3f, 2f, 1.2f, 0.6f, 0.3f, 0f, 0f, 0f)

    /** How far right of its place in the full logo the icon is at [frame], in SVG units. */
    fun iconShiftUnits(frame: Float): Float =
        CENTERED_ICON_SHIFT_UNITS * (1f - easeInOutCubic((frame - SLIDE_START_FRAME) / SLIDE_FRAMES))

    /** Where one letter is at [frame]. */
    data class LetterState(
        /** Distance below the letter's final position, in SVG units. */
        val offsetUnits: Float,
        /** 0 = invisible, 1 = fully visible. */
        val alpha: Float,
        /** Vertical Gaussian blur (sigma) in SVG units; horizontal blur is half of it. */
        val blurUnits: Float,
    )

    /** State of the letter with animation [step] (J=0 … T=9, see LogoPaths) at [frame]. */
    fun letter(step: Int, frame: Float): LetterState {
        val x = frame - (LETTER_BASE_FRAME + step)
        if (x < 0f) return LetterState(LETTER_OFFSET_UNITS[0], 0f, LETTER_BLUR_UNITS[0])
        return LetterState(
            offsetUnits = interpolate(LETTER_OFFSET_UNITS, x),
            alpha = interpolate(LETTER_ALPHA, x),
            blurUnits = interpolate(LETTER_BLUR_UNITS, x),
        )
    }

    /** The frame shown [elapsedNanos] after the app splash took over. */
    fun frameAt(elapsedNanos: Long): Float =
        START_FRAME + (elapsedNanos.coerceAtLeast(0L) / 1_000_000_000f) * FPS

    /** Nanoseconds from the start of the app splash until the fade begins. */
    val NANOS_UNTIL_FADE: Long = (((FADE_START_FRAME - START_FRAME) / FPS) * 1_000_000_000L).toLong()

    internal fun easeInOutCubic(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return if (x < 0.5f) 4f * x * x * x else 1f - (-2f * x + 2f).pow(3) / 2f
    }

    /** Linear interpolation in a per-frame table, holding the end values outside it. */
    internal fun interpolate(values: FloatArray, x: Float): Float {
        if (x <= 0f) return values.first()
        if (x >= values.size - 1) return values.last()
        val i = floor(x).toInt()
        return values[i] + (values[i + 1] - values[i]) * (x - i)
    }
}
