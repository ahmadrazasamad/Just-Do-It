package com.justdoit.app.ui.splash

import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the app splash timing against the measured tables in docs/splash-reference/splash-timing.md. */
class SplashTimelineTest {

    private val eps = 1e-4f

    @Test
    fun `icon starts centered and holds until the slide begins`() {
        assertEquals(82.6f, SplashTimeline.iconShiftUnits(SplashTimeline.START_FRAME), eps)
        assertEquals(82.6f, SplashTimeline.iconShiftUnits(47f), eps)
        assertEquals(82.6f, SplashTimeline.iconShiftUnits(48f), eps)
    }

    @Test
    fun `icon is halfway at the middle of the slide and in place at frame 66`() {
        assertEquals(41.3f, SplashTimeline.iconShiftUnits(57f), eps)
        assertEquals(0f, SplashTimeline.iconShiftUnits(66f), eps)
        assertEquals(0f, SplashTimeline.iconShiftUnits(90f), eps)
    }

    @Test
    fun `slide eases in and out`() {
        // Ease-in-out cubic: slow at both ends, so a quarter of the time moves the icon 1/16 of the way.
        assertEquals(82.6f * (1 - 1f / 16), SplashTimeline.iconShiftUnits(48f + 18f / 4), eps)
    }

    @Test
    fun `a letter is invisible before its start frame`() {
        val j = SplashTimeline.letter(step = 0, frame = 61.9f)
        assertEquals(0f, j.alpha, eps)
    }

    @Test
    fun `letters follow the measured curve`() {
        // J (step 0) starts at frame 62.
        assertEquals(SplashTimeline.LetterState(46f, 0.12f, 4f), SplashTimeline.letter(0, 62f))
        assertEquals(SplashTimeline.LetterState(24f, 0.60f, 3f), SplashTimeline.letter(0, 63f))
        assertEquals(SplashTimeline.LetterState(7.9f, 0.89f, 0.6f), SplashTimeline.letter(0, 66f))
        // Halfway between x = 0 and x = 1.
        val half = SplashTimeline.letter(0, 62.5f)
        assertEquals(35f, half.offsetUnits, eps)
        assertEquals(0.36f, half.alpha, eps)
        assertEquals(3.5f, half.blurUnits, eps)
    }

    @Test
    fun `later letters start one frame per step later and land at rest`() {
        // The last T has step 9: it starts at frame 71 and lands at frame 79.
        assertEquals(0f, SplashTimeline.letter(9, 70.9f).alpha, eps)
        assertEquals(SplashTimeline.LetterState(46f, 0.12f, 4f), SplashTimeline.letter(9, 71f))
        assertEquals(SplashTimeline.LetterState(0f, 1f, 0f), SplashTimeline.letter(9, 79f))
        assertEquals(SplashTimeline.LetterState(0f, 1f, 0f), SplashTimeline.letter(9, 100f))
    }

    @Test
    fun `frames advance at 30 per second from the handover`() {
        assertEquals(45f, SplashTimeline.frameAt(0L), eps)
        assertEquals(60f, SplashTimeline.frameAt(500_000_000L), eps)
        assertEquals(45f, SplashTimeline.frameAt(-5L), eps)
    }

    @Test
    fun `fade starts about 0_7 s after the last letter lands`() {
        val holdSeconds = (SplashTimeline.FADE_START_FRAME - 79f) / SplashTimeline.FPS
        assertEquals(0.73f, holdSeconds, 0.01f)
        assertEquals(1_866_666_666.0, SplashTimeline.NANOS_UNTIL_FADE.toDouble(), 1_000.0)
    }
}
