package com.justdoit.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject
import javax.inject.Singleton

/** The daily summary: one notification a day listing overdue tasks and the rest of today's. */
data class SummarySettings(
    val enabled: Boolean = true,
    val time: LocalTime = LocalTime.of(9, 0),
)

/** Where automatic backups go and what the last one was. */
data class BackupSettings(
    /** The folder picked in Settings (a Storage Access Framework tree URI), or null. */
    val folderUri: String? = null,
    val lastBackupAt: Long? = null,
    val lastBackupName: String? = null,
    /** The change counter the last backup reflects (unchanged = nothing to back up). */
    val lastBackupCounter: Long? = null,
    /** The folder the last backup went to. */
    val lastBackupFolder: String? = null,
    /** "Copy your backup off the phone" once a month. */
    val monthlyReminder: Boolean = true,
    /** When the monthly reminder last showed, or the latest backup was last shared. */
    val lastOffPhoneAt: Long? = null,
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/**
 * App settings (DataStore): reminders, reading aloud, Trash and backups. (The theme is in
 * [ThemeSetting]: it must be read before the first frame. The default list is a flag in the
 * database.)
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

    /** "Read reminders aloud": on by default. */
    val readAloud: Flow<Boolean> = store.data.map { it[READ_ALOUD] ?: true }.distinctUntilChanged()

    suspend fun readAloudNow(): Boolean = readAloud.first()

    suspend fun setReadAloud(enabled: Boolean) {
        store.edit { it[READ_ALOUD] = enabled }
    }

    /** Which encouraging line the last spoken summary used (-1 = none yet). */
    /** The day the daily summary was last shown (so it shows at most once a day). */
    suspend fun summaryShownOn(): LocalDate? = store.data.first()[SUMMARY_SHOWN_ON]?.let(LocalDate::parse)

    suspend fun setSummaryShownOn(day: LocalDate) {
        store.edit { it[SUMMARY_SHOWN_ON] = day.toString() }
    }

    suspend fun lastEncouragement(): Int = store.data.first()[LAST_ENCOURAGEMENT] ?: -1

    suspend fun setLastEncouragement(index: Int) {
        store.edit { it[LAST_ENCOURAGEMENT] = index }
    }

    val backup: Flow<BackupSettings> = store.data
        .map { prefs ->
            BackupSettings(
                folderUri = prefs[BACKUP_FOLDER],
                lastBackupAt = prefs[BACKUP_LAST_AT],
                lastBackupName = prefs[BACKUP_LAST_NAME],
                lastBackupCounter = prefs[BACKUP_LAST_COUNTER],
                lastBackupFolder = prefs[BACKUP_LAST_FOLDER],
                monthlyReminder = prefs[BACKUP_MONTHLY_REMINDER] ?: true,
                lastOffPhoneAt = prefs[BACKUP_LAST_OFF_PHONE],
            )
        }
        .distinctUntilChanged()

    suspend fun backupNow(): BackupSettings = backup.first()

    suspend fun setBackupFolder(uri: String) {
        store.edit { it[BACKUP_FOLDER] = uri }
    }

    suspend fun setLastBackup(at: Long, name: String, counter: Long, folder: String) {
        store.edit {
            it[BACKUP_LAST_AT] = at
            it[BACKUP_LAST_NAME] = name
            it[BACKUP_LAST_COUNTER] = counter
            it[BACKUP_LAST_FOLDER] = folder
        }
    }

    suspend fun setMonthlyReminder(enabled: Boolean) {
        store.edit { it[BACKUP_MONTHLY_REMINDER] = enabled }
    }

    suspend fun setLastOffPhone(at: Long) {
        store.edit { it[BACKUP_LAST_OFF_PHONE] = at }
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
        val READ_ALOUD = booleanPreferencesKey("read_aloud")
        val LAST_ENCOURAGEMENT = intPreferencesKey("last_encouragement")
        val SUMMARY_SHOWN_ON = stringPreferencesKey("summary_shown_on")
        val BACKUP_FOLDER = stringPreferencesKey("backup_folder_uri")
        val BACKUP_LAST_AT = longPreferencesKey("backup_last_at")
        val BACKUP_LAST_NAME = stringPreferencesKey("backup_last_name")
        val BACKUP_LAST_COUNTER = longPreferencesKey("backup_last_counter")
        val BACKUP_LAST_FOLDER = stringPreferencesKey("backup_last_folder")
        val BACKUP_MONTHLY_REMINDER = booleanPreferencesKey("backup_monthly_reminder")
        val BACKUP_LAST_OFF_PHONE = longPreferencesKey("backup_last_off_phone")
        const val DEFAULT_SUMMARY_MINUTE = 9 * 60
    }
}
