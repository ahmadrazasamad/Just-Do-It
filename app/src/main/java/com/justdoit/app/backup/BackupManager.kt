package com.justdoit.app.backup

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.core.net.toUri
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.settings.BackupSettings
import com.justdoit.app.data.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** What a backup attempt did. */
sealed interface BackupOutcome {
    data class Written(val name: String) : BackupOutcome

    /** Nothing changed since the last backup (made at [lastAt]), so no new file. */
    data class Unchanged(val lastAt: Long) : BackupOutcome

    data object NoFolder : BackupOutcome

    /** The app lost access to the folder (e.g. after a reinstall): pick it again in Settings. */
    data object FolderLost : BackupOutcome

    data class Failed(val message: String) : BackupOutcome
}

enum class ImportMode { MERGE, REPLACE }

/** What an import did; [safetyBackup] is the file saved before a Replace. */
data class ImportReport(val mode: ImportMode, val result: ImportResult, val safetyBackup: String?)

/** A Replace import couldn't start because its safety backup couldn't be written. Nothing changed. */
class SafetyBackupException(message: String) : Exception(message)

/**
 * Backups: the automatic daily backup and "Back up now" (into the chosen folder, with the
 * retention rule), manual export and import, "Share latest backup" and the monthly reminder.
 * One backup or import runs at a time.
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: BackupStore,
    private val folder: BackupFolder,
    private val settings: SettingsStore,
    private val time: TimeSource,
    private val notifications: BackupNotifications,
) {
    private val mutex = Mutex()
    private val resolver = context.contentResolver

    val state: Flow<BackupSettings> = settings.backup

    private val _folderLost = MutableStateFlow(false)

    /** A folder was picked but the app can no longer write to it. */
    val folderLost: StateFlow<Boolean> = _folderLost.asStateFlow()

    /** Re-checks access to the backup folder (on start, on resume, before each backup). */
    suspend fun checkFolder(): Boolean {
        val uri = settings.backupNow().folderUri
        val lost = uri != null && !folder.hasAccess(uri.toUri())
        _folderLost.value = lost
        return !lost
    }

    fun folderName(uri: String): String? = folder.displayName(uri.toUri())

    suspend fun chooseFolder(tree: Uri) {
        val previous = settings.backupNow().folderUri?.toUri()
        folder.take(tree, previous)
        settings.setBackupFolder(tree.toString())
        checkFolder()
    }

    /**
     * Writes a backup into the folder unless nothing changed since the last one (so identical
     * copies never push out older, different ones), then removes what the retention rule no
     * longer keeps. Used by the daily job and by "Back up now".
     */
    suspend fun backUp(): BackupOutcome = mutex.withLock {
        withContext(Dispatchers.IO) {
            try {
                val saved = settings.backupNow()
                val tree = saved.folderUri?.toUri() ?: return@withContext BackupOutcome.NoFolder
                if (!checkFolder()) return@withContext BackupOutcome.FolderLost
                val names = folder.files(tree).map { it.name }
                val counter = store.changeCounter()
                val unchanged = saved.lastBackupCounter == counter &&
                    saved.lastBackupFolder == saved.folderUri &&
                    saved.lastBackupName?.let { it in names } == true
                if (unchanged && saved.lastBackupAt != null) return@withContext BackupOutcome.Unchanged(saved.lastBackupAt)

                val now = time.nowMillis()
                val name = unique(names) { BackupRetention.fileName(localNow(now), it) }
                val written = writeVerified(tree, name)
                settings.setLastBackup(now, name, written, saved.folderUri)
                applyRetention(tree)
                Log.i(TAG, "Backup written: $name")
                BackupOutcome.Written(name)
            } catch (e: Exception) {
                Log.w(TAG, "Backup failed", e)
                BackupOutcome.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Removes the regular backups the rule no longer keeps (never any other file). */
    private fun applyRetention(tree: Uri) {
        val files = folder.files(tree)
        val remove = BackupRetention.toDelete(files.map { it.name }).toSet()
        files.filter { it.name in remove }.forEach {
            if (folder.delete(it.uri)) Log.i(TAG, "Old backup removed: ${it.name}")
        }
    }

    /**
     * Writes a JSON backup to a new file and reads it back to check it. A file that doesn't
     * read back is removed and the attempt fails. Returns the change counter it reflects.
     */
    private suspend fun writeVerified(tree: Uri, name: String): Long {
        val file = folder.create(tree, name)
        try {
            val counter = resolver.openOutputStream(file, "wt")?.use { store.writeJson(it) }
                ?: throw IllegalStateException("Couldn't write $name")
            resolver.openInputStream(file)?.use { BackupFormat.read(it) }
                ?: throw IllegalStateException("Couldn't read $name back")
            return counter
        } catch (e: Exception) {
            folder.delete(file)
            throw e
        }
    }

    private fun localNow(now: Long): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), time.zone())

    private fun unique(taken: Collection<String>, name: (Int) -> String): String {
        var index = 1
        while (name(index) in taken) index++
        return name(index)
    }

    // ---- Export and import ------------------------------------------------------------------

    suspend fun exportJson(target: Uri) = mutex.withLock {
        withContext(Dispatchers.IO) {
            resolver.openOutputStream(target, "wt")?.use { store.writeJson(it) } ?: throw IllegalStateException("Couldn't write the file")
        }
    }

    suspend fun exportCsv(target: Uri) = mutex.withLock {
        withContext(Dispatchers.IO) {
            resolver.openOutputStream(target, "wt")?.use { store.writeCsv(it) } ?: throw IllegalStateException("Couldn't write the file")
        }
    }

    /** Reads and checks a backup file; throws [BackupFileException] if it can't be imported. */
    suspend fun read(source: Uri): BackupData = withContext(Dispatchers.IO) {
        try {
            resolver.openInputStream(source)?.use { BackupFormat.read(it) }
        } catch (e: BackupFileException) {
            throw e
        } catch (e: Exception) {
            throw BackupFileException("This file couldn't be opened, so nothing was imported.")
        } ?: throw BackupFileException("This file couldn't be opened, so nothing was imported.")
    }

    /**
     * Imports [data]. **Replace** first writes a safety backup of the current data into the
     * backup folder (checked by reading it back); if that fails, nothing is changed. The import
     * itself is one database transaction.
     */
    suspend fun importBackup(data: BackupData, mode: ImportMode): ImportReport = mutex.withLock {
        withContext(Dispatchers.IO) {
            when (mode) {
                ImportMode.MERGE -> ImportReport(mode, store.merge(data), null)
                ImportMode.REPLACE -> {
                    val safety = writeSafetyBackup()
                    ImportReport(mode, store.replaceWith(data), safety)
                }
            }
        }
    }

    private suspend fun writeSafetyBackup(): String {
        val tree = settings.backupNow().folderUri?.toUri()
            ?: throw SafetyBackupException("Pick a backup folder first: Replace saves a copy of your current tasks there.")
        if (!checkFolder()) throw SafetyBackupException("The app can't reach the backup folder any more. Pick it again first.")
        return try {
            val name = unique(folder.files(tree).map { it.name }) { BackupRetention.safetyFileName(localNow(time.nowMillis()), it) }
            writeVerified(tree, name)
            Log.i(TAG, "Safety backup written: $name")
            name
        } catch (e: Exception) {
            Log.w(TAG, "Safety backup failed", e)
            throw SafetyBackupException("The safety copy couldn't be saved, so nothing was replaced.")
        }
    }

    // ---- Getting backups off the phone -----------------------------------------------------

    /** The newest regular backup in the folder, or null. */
    suspend fun latestBackup(): FolderFile? = withContext(Dispatchers.IO) {
        val tree = settings.backupNow().folderUri?.toUri() ?: return@withContext null
        if (!folder.hasAccess(tree)) return@withContext null
        val files = folder.files(tree)
        val name = BackupRetention.latest(files.map { it.name }) ?: return@withContext null
        files.first { it.name == name }
    }

    /** The Android share sheet for the newest backup, or null if there's none yet. */
    suspend fun shareLatest(): Intent? {
        val latest = latestBackup() ?: return null
        val send = Intent(Intent.ACTION_SEND)
            .setType(BackupFolder.MIME_JSON)
            .putExtra(Intent.EXTRA_STREAM, latest.uri)
            .putExtra(Intent.EXTRA_SUBJECT, latest.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(latest.name, latest.uri)
        settings.setLastOffPhone(time.nowMillis())
        notifications.cancelOffPhoneReminder()
        return Intent.createChooser(send, "Share latest backup")
    }

    /**
     * The monthly "Copy your backup off the phone" reminder: shown when 30 days have passed since
     * the last reminder or share. The count starts when there's a first backup.
     */
    suspend fun remindOffPhoneIfDue() {
        val saved = settings.backupNow()
        if (!saved.monthlyReminder || latestBackup() == null) return
        val now = time.nowMillis()
        val last = saved.lastOffPhoneAt
        if (last == null) {
            settings.setLastOffPhone(now)
        } else if (now - last >= TimeUnit.DAYS.toMillis(OFF_PHONE_DAYS)) {
            notifications.showOffPhoneReminder()
            settings.setLastOffPhone(now)
        }
    }

    private companion object {
        const val TAG = "JustDoItBackup"
        const val OFF_PHONE_DAYS = 30L
    }
}
