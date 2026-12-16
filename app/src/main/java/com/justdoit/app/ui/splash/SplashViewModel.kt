package com.justdoit.app.ui.splash

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import java.util.concurrent.atomic.AtomicBoolean

/**
 * True only for the first activity of this app process, i.e. a cold start. Returning to the
 * app, or reopening it while the process is still alive, doesn't play the app splash again.
 */
internal object ColdStart {
    private val claimed = AtomicBoolean(false)

    /** Returns true the first time it's called in this process, false afterwards. */
    fun claim(): Boolean = claimed.compareAndSet(false, true)
}

/**
 * State of the app splash. Kept in a ViewModel so a rotation during the splash doesn't restart
 * or cut it. Times are System.nanoTime() values, the clock Compose's frame times use.
 */
class SplashViewModel : ViewModel() {

    private var decided = false

    /** Whether the app splash plays at all. Set once by [decide]. */
    var playsAppSplash: Boolean = false
        private set

    /** When the system splash was removed and the app splash timeline started; null = not yet. */
    var startNanos: Long? by mutableStateOf(null)
        private set

    /** When the user tapped to skip; the fade starts then. */
    var skipNanos: Long? by mutableStateOf(null)
        private set

    /** True once the splash has faded out (or if it doesn't play). */
    var isFinished: Boolean by mutableStateOf(true)
        private set

    /**
     * Decides, once per ViewModel, whether the app splash plays. Call it from the activity's
     * onCreate with whether the activity was restored from saved state.
     *
     * - Cold start (new process, nothing restored): plays.
     * - Returning after Android killed the process in the background (new process, but the
     *   activity is restored from saved state): doesn't play; the user goes straight back to
     *   the screen they were on.
     * - Rotation: the ViewModel survives, so the first decision stands and a running splash
     *   carries on.
     * - Reopening while the process is alive: [ColdStart] has already been claimed; doesn't play.
     * - Opened from a notification or the widget ([openedFromLink]): doesn't play; the user
     *   goes straight to the task or screen they tapped.
     */
    fun decide(restoredFromSavedState: Boolean, openedFromLink: Boolean = false) {
        if (decided) return
        // Claimed either way, so later launches in this process skip the splash too.
        decide(restoredFromSavedState, newProcess = ColdStart.claim(), openedFromLink = openedFromLink)
    }

    /** [decide] with the "first activity of this process" answer given (for tests). */
    internal fun decide(restoredFromSavedState: Boolean, newProcess: Boolean, openedFromLink: Boolean = false) {
        if (decided) return
        decided = true
        playsAppSplash = newProcess && !restoredFromSavedState && !openedFromLink
        isFinished = !playsAppSplash
    }

    fun start(nowNanos: Long) {
        if (startNanos == null) startNanos = nowNanos
    }

    /**
     * A tap skips to the fade-out. A tap once the fade has already begun is ignored (it would
     * restart the fade, and the splash would jump back to fully visible).
     */
    fun skip(nowNanos: Long) {
        val start = startNanos ?: return
        if (skipNanos == null && nowNanos < start + SplashTimeline.NANOS_UNTIL_FADE) skipNanos = nowNanos
    }

    fun finish() {
        isFinished = true
    }
}
