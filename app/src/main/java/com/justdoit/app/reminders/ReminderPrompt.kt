package com.justdoit.app.reminders

import com.justdoit.app.data.settings.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Asks for the notification permission at a sensible moment: right after the first task is
 * saved (not on first launch). The app explains first; Android's own dialog follows.
 */
@Singleton
class ReminderPrompt @Inject constructor(
    private val settings: SettingsStore,
    private val notifications: ReminderNotifications,
) {
    private val _show = MutableStateFlow(false)

    /** True while the explanation should be on screen. */
    val show: StateFlow<Boolean> = _show.asStateFlow()

    /** Call after a task is saved. */
    suspend fun taskSaved() {
        if (!notifications.enabled() && !settings.notificationPromptShown.first()) _show.value = true
    }

    /** The explanation was answered (either way): it isn't shown again; the banner takes over. */
    suspend fun answered() {
        _show.value = false
        settings.setNotificationPromptShown()
    }
}
