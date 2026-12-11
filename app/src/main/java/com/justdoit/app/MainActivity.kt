package com.justdoit.app

import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.splashscreen.SplashScreenViewProvider
import com.justdoit.app.ui.home.DatabaseCheckViewModel
import com.justdoit.app.ui.home.PlaceholderHomeScreen
import com.justdoit.app.ui.splash.AppSplash
import com.justdoit.app.ui.splash.SplashViewModel
import com.justdoit.app.ui.theme.JustDoItTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlin.math.abs

/**
 * The app's single activity. It's an AppCompatActivity so the Light/Dark override from
 * Settings (Phase 7) can be applied app-wide with AppCompatDelegate.
 *
 * Splash, on a cold start:
 * 1. The system splash (Android 12+) plays the animated icon: ring, then tick.
 * 2. It stays up until that animation has fully played, then disappears at once. Underneath,
 *    the app splash already shows the identical picture, so nothing jumps.
 * 3. The app splash (Compose) slides the icon left, brings in the text and fades into the
 *    main screen, which has been loading underneath all along.
 * When returning to the app instead (also after Android killed it in the background), there's
 * no app splash: the system splash goes as soon as the app is ready, showing the restored screen.
 */
@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val splash: SplashViewModel by viewModels()
    private val databaseCheck: DatabaseCheckViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        splash.decide(restoredFromSavedState = savedInstanceState != null)
        Log.d(TAG, "App splash: plays=${splash.playsAppSplash}, restored=${savedInstanceState != null}")
        splashScreen.setOnExitAnimationListener { provider -> handOverFromSystemSplash(provider) }
        if (savedInstanceState != null && splash.playsAppSplash) {
            // Rotated during the splash, before the system splash handed over: no handover will
            // come for this activity, so start the app splash now instead of waiting forever.
            splash.start(System.nanoTime())
        }

        setContent {
            JustDoItTheme {
                Box(Modifier.fillMaxSize()) {
                    PlaceholderHomeScreen(databaseCheck.lines)
                    if (!splash.isFinished) AppSplash(splash)
                }
            }
        }
    }

    /**
     * Called once the app has drawn its first frame. Keeps the system splash until its icon
     * animation has played to the end, then removes it instantly and starts the app splash.
     */
    private fun handOverFromSystemSplash(provider: SplashScreenViewProvider) {
        if (!splash.playsAppSplash) {
            provider.remove()
            return
        }
        val remaining = remainingIconAnimationMillis(provider)
        provider.view.postDelayed({
            provider.remove()
            splash.start(System.nanoTime())
        }, remaining)
    }

    /** How much of the system splash icon animation is still to play, in milliseconds. */
    private fun remainingIconAnimationMillis(provider: SplashScreenViewProvider): Long {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0L // static icon before Android 12
        val start = provider.iconAnimationStartMillis
        val duration = resources.getInteger(R.integer.splash_icon_duration_ms).toLong()
        // The start time's clock isn't documented; accept wall-clock or uptime, whichever matches.
        val elapsed = listOf(System.currentTimeMillis(), SystemClock.uptimeMillis())
            .map { it - start }
            .firstOrNull { start > 0 && abs(it) < 60_000 }
        val remaining = if (elapsed == null) 0L else (duration - elapsed).coerceIn(0L, duration)
        Log.d(TAG, "System splash: icon start=$start, reported duration=${provider.iconAnimationDurationMillis}, elapsed=$elapsed, waiting $remaining ms")
        return remaining
    }

    private companion object {
        const val TAG = "JustDoItSplash"
    }
}
