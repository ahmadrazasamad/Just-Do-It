package com.justdoit.app.data.settings

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** The Theme choice in Settings. */
enum class ThemeChoice(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
}

/**
 * The app's Light/Dark choice, applied app-wide so `values-night` resources and the system
 * splash follow it too, not just Compose.
 *
 * - Android 12+: UiModeManager.setApplicationNightMode. Android keeps the choice itself, even
 *   before the app starts, so the system splash already has the right colours.
 * - Android 8–11: AppCompatDelegate.setDefaultNightMode, applied again at every app start
 *   ([applySaved]), before any screen opens.
 *
 * Stored in SharedPreferences rather than DataStore because it must be read synchronously at
 * app start, before the first frame.
 */
@Singleton
class ThemeSetting @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("appearance", Context.MODE_PRIVATE)
    private val _choice = MutableStateFlow(read())
    val choice: StateFlow<ThemeChoice> = _choice.asStateFlow()

    fun set(choice: ThemeChoice) {
        if (choice == _choice.value) return
        prefs.edit { putString(KEY, choice.name) }
        _choice.value = choice
        apply(choice)
    }

    /** Called once at app start. */
    fun applySaved() {
        val choice = _choice.value
        // On Android 12+ the system already remembers it; set it again only if it's not the
        // default, in case the saved choice came back from a backup on a new phone.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && choice == ThemeChoice.SYSTEM) return
        apply(choice)
    }

    private fun apply(choice: ThemeChoice) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val mode = when (choice) {
                ThemeChoice.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                ThemeChoice.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeChoice.DARK -> UiModeManager.MODE_NIGHT_YES
            }
            context.getSystemService(UiModeManager::class.java).setApplicationNightMode(mode)
        } else {
            AppCompatDelegate.setDefaultNightMode(
                when (choice) {
                    ThemeChoice.SYSTEM -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    ThemeChoice.LIGHT -> AppCompatDelegate.MODE_NIGHT_NO
                    ThemeChoice.DARK -> AppCompatDelegate.MODE_NIGHT_YES
                },
            )
        }
    }

    private fun read(): ThemeChoice =
        prefs.getString(KEY, null)?.let { saved -> ThemeChoice.entries.firstOrNull { it.name == saved } } ?: ThemeChoice.SYSTEM

    private companion object {
        const val KEY = "theme"
    }
}
