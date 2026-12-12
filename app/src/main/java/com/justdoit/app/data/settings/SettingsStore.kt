package com.justdoit.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** The daily summary: one notification a day listing overdue tasks and the rest of today's. */
data class SummarySettings(
    val enabled: Boolean = true,
    val time: LocalTime = LocalTime.of(9, 0),
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * App settings (DataStore): reminders and Trash. Phase 7 adds the rest of the Settings screen
 * here. (The theme is in [ThemeSetting]: it must be read before the first frame.)
 */
@Singleton
class SettingsStore @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.settingsDataStore

    val summary: Flow<SummarySettings> = store.data
        .map { prefs ->
            SummarySettings(
                enabled = prefs[SUMMARY_ENABLED] ?: true,
                time = LocalTime.ofSecondOfDay(((prefs[SUMMARY_MINUTE] ?: DEFAULT_SUMMARY_MINUTE) * 60L).coerceIn(0, 86_399)),
            )
        }
        .distinctUntilChanged()

    suspend fun summaryNow(): SummarySettings = summary.first()

    suspend fun setSummaryEnabled(enabled: Boolean) {
        store.edit { it[SUMMARY_ENABLED] = enabled }
    }

    suspend fun setSummaryTime(time: LocalTime) {
        store.edit { it[SUMMARY_MINUTE] = time.hour * 60 + time.minute }
    }

    /**
     * "Empty Trash automatically": true = after 30 days (the default), false = never.
     * Only Trash is ever emptied; active and completed tasks are never touched.
     */
    val trashAutoEmpty: Flow<Boolean> = store.data.map { it[TRASH_AUTO_EMPTY] ?: true }.distinctUntilChanged()

    suspend fun trashAutoEmptyNow(): Boolean = trashAutoEmpty.first()

    suspend fun setTrashAutoEmpty(enabled: Boolean) {
        store.edit { it[TRASH_AUTO_EMPTY] = enabled }
    }

    /** True once the app has explained reminders and asked for the notification permission. */
    val notificationPromptShown: Flow<Boolean> = store.data.map { it[PROMPT_SHOWN] ?: false }.distinctUntilChanged()

    suspend fun setNotificationPromptShown() {
        store.edit { it[PROMPT_SHOWN] = true }
    }

    /** How often the app has shown Android's permission dialog (Android stops showing it after 2 refusals). */
    val notificationRequests: Flow<Int> = store.data.map { it[PERMISSION_REQUESTS] ?: 0 }.distinctUntilChanged()

    suspend fun countNotificationRequest() {
        store.edit { it[PERMISSION_REQUESTS] = (it[PERMISSION_REQUESTS] ?: 0) + 1 }
    }

    private companion object {
        val SUMMARY_ENABLED = booleanPreferencesKey("summary_enabled")
        val SUMMARY_MINUTE = intPreferencesKey("summary_minute_of_day")
        val PROMPT_SHOWN = booleanPreferencesKey("notification_prompt_shown")
        val PERMISSION_REQUESTS = intPreferencesKey("notification_permission_requests")
        val TRASH_AUTO_EMPTY = booleanPreferencesKey("trash_auto_empty")
        const val DEFAULT_SUMMARY_MINUTE = 9 * 60
    }
}
