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

    /** Whether the app splash plays at all (only on a cold start). */
    val playsAppSplash: Boolean = ColdStart.claim()

    /** When the system splash was removed and the app splash timeline started; null = not yet. */
    var startNanos: Long? by mutableStateOf(null)
        private set

    /** When the user tapped to skip; the fade starts then. */
    var skipNanos: Long? by mutableStateOf(null)
        private set

    /** True once the splash has faded out (or never played). */
    var isFinished: Boolean by mutableStateOf(!playsAppSplash)
        private set

    fun start(nowNanos: Long) {
        if (startNanos == null) startNanos = nowNanos
    }

    fun skip(nowNanos: Long) {
        if (startNanos != null && skipNanos == null) skipNanos = nowNanos
    }

    fun finish() {
        isFinished = true
    }
}
