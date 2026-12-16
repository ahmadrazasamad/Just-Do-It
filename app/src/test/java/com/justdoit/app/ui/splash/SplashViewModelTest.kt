package com.justdoit.app.ui.splash

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the app splash plays, and that rotation keeps a running splash going. */
class SplashViewModelTest {

    @Test
    fun `cold start plays the splash`() {
        val vm = SplashViewModel().apply { decide(restoredFromSavedState = false, newProcess = true) }
        assertTrue(vm.playsAppSplash)
        assertFalse(vm.isFinished)
    }

    @Test
    fun `returning after the process was killed in the background doesn't play it`() {
        val vm = SplashViewModel().apply { decide(restoredFromSavedState = true, newProcess = true) }
        assertFalse(vm.playsAppSplash)
        assertTrue(vm.isFinished)
    }

    @Test
    fun `reopening while the process is alive doesn't play it`() {
        val vm = SplashViewModel().apply { decide(restoredFromSavedState = false, newProcess = false) }
        assertFalse(vm.playsAppSplash)
        assertTrue(vm.isFinished)
    }

    @Test
    fun `opening from the widget or a notification doesn't play it, even on a cold start`() {
        val vm = SplashViewModel().apply { decide(restoredFromSavedState = false, newProcess = true, openedFromLink = true) }
        assertFalse(vm.playsAppSplash)
        assertTrue(vm.isFinished)
    }

    @Test
    fun `rotation during the splash keeps the first decision`() {
        val vm = SplashViewModel()
        vm.decide(restoredFromSavedState = false, newProcess = true)
        vm.start(nowNanos = 1_000L)
        // The recreated activity reports "restored", but the same ViewModel has already decided.
        vm.decide(restoredFromSavedState = true, newProcess = false)
        assertTrue(vm.playsAppSplash)
        assertFalse(vm.isFinished)
        vm.start(nowNanos = 5_000L) // a second start doesn't restart the timeline
        assertEquals(1_000L, vm.startNanos)
    }

    @Test
    fun `tap to skip only counts once the splash has started`() {
        val vm = SplashViewModel().apply { decide(restoredFromSavedState = false, newProcess = true) }
        vm.skip(nowNanos = 10L)
        assertNull(vm.skipNanos)
        vm.start(nowNanos = 20L)
        vm.skip(nowNanos = 30L)
        assertEquals(30L, vm.skipNanos)
    }

    @Test
    fun `a tap once the fade has begun is ignored`() {
        val vm = SplashViewModel()
        vm.start(nowNanos = 0L)
        vm.skip(nowNanos = SplashTimeline.NANOS_UNTIL_FADE + 1)
        assertNull(vm.skipNanos)
        vm.skip(nowNanos = SplashTimeline.NANOS_UNTIL_FADE - 1)
        assertEquals(SplashTimeline.NANOS_UNTIL_FADE - 1, vm.skipNanos)
    }
}
