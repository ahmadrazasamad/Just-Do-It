package com.justdoit.app.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.backup.BackupData
import com.justdoit.app.backup.BackupFileException
import com.justdoit.app.backup.BackupManager
import com.justdoit.app.backup.BackupOutcome
import com.justdoit.app.backup.BackupStore
import com.justdoit.app.backup.ImportMode
import com.justdoit.app.backup.ImportReport
import com.justdoit.app.backup.SafetyBackupException
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.settings.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject

data class BackupUi(
    val folderChosen: Boolean = false,
    val folderName: String? = null,
    val folderLost: Boolean = false,
    val lastBackupAt: LocalDateTime? = null,
    val monthlyReminder: Boolean = true,
)

/** A backup file the user picked to import, read and checked, waiting for Merge or Replace. */
data class PendingImport(val data: BackupData, val exportedAt: LocalDateTime?, val phoneLists: Int, val phoneTasks: Int)

/** The Backup section of Settings. */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val manager: BackupManager,
    private val store: BackupStore,
    private val settings: SettingsStore,
    private val time: TimeSource,
) : ViewModel() {

    private val folderName = MutableStateFlow<String?>(null)

    val ui: StateFlow<BackupUi> = combine(manager.state, manager.folderLost, folderName) { saved, lost, name ->
        BackupUi(
            folderChosen = saved.folderUri != null,
            folderName = name,
            folderLost = lost,
            lastBackupAt = saved.lastBackupAt?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), time.zone()) },
            monthlyReminder = saved.monthlyReminder,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BackupUi())

    private val _busy = MutableStateFlow<String?>(null)

    /** What's running ("Backing up…"), or null. Buttons wait while something runs. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    private val _pending = MutableStateFlow<PendingImport?>(null)
    val pendingImport: StateFlow<PendingImport?> = _pending.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)
    val messages: Flow<String> = _messages.receiveAsFlow()

    /** Activities to open (the share sheet). */
    private val _launch = Channel<Intent>(Channel.BUFFERED)
    val launch: Flow<Intent> = _launch.receiveAsFlow()

    init {
        viewModelScope.launch {
            manager.state.map { it.folderUri }.collect { uri -> refreshFolder(uri) }
        }
    }

    /** Re-checks the folder (the screen calls this when it comes back to the front). */
    fun refresh() {
        viewModelScope.launch { refreshFolder(settings.backupNow().folderUri) }
    }

    private suspend fun refreshFolder(uri: String?) {
        manager.checkFolder()
        folderName.value = uri?.let { withContext(Dispatchers.IO) { manager.folderName(it) } }
    }

    fun today(): LocalDate = time.today()

    fun chooseFolder(tree: Uri) = run("Saving the folder…") {
        manager.chooseFolder(tree)
        refreshFolder(tree.toString())
        // The first backup right away, so "Share latest backup" works at once.
        report(manager.backUp())
    }

    fun backUpNow() = run("Backing up…") { report(manager.backUp()) }

    private suspend fun report(outcome: BackupOutcome) {
        _messages.send(
            when (outcome) {
                is BackupOutcome.Written -> "Backed up: ${outcome.name}"
                is BackupOutcome.Unchanged -> "Nothing changed since the last backup, so no new copy was needed"
                BackupOutcome.NoFolder -> "Pick a backup folder first"
                BackupOutcome.FolderLost -> "The app can't reach the backup folder any more. Pick it again."
                is BackupOutcome.Failed -> "The backup failed: ${outcome.message}"
            },
        )
    }

    fun share() = run("Preparing…") {
        val intent = manager.shareLatest()
        if (intent == null) {
            _messages.send(if (settings.backupNow().folderUri == null) "Pick a backup folder first" else "There's no backup to share yet. Tap \"Back up now\".")
        } else {
            _launch.send(intent)
        }
    }

    fun setMonthlyReminder(enabled: Boolean) {
        viewModelScope.launch { settings.setMonthlyReminder(enabled) }
    }

    fun exportJson(target: Uri) = run("Exporting…") {
        manager.exportJson(target)
        _messages.send("Exported. You can import this file later.")
    }

    fun exportCsv(target: Uri) = run("Exporting…") {
        manager.exportCsv(target)
        _messages.send("Exported for Excel and Google Sheets")
    }

    /** Reads and checks the picked file first; nothing changes until Merge or Replace is chosen. */
    fun pickImport(source: Uri) = run("Reading the backup…") {
        try {
            val data = manager.read(source)
            val snapshot = store.snapshot()
            _pending.value = PendingImport(
                data = data,
                exportedAt = data.exportedAt.takeIf { it > 0 }?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), time.zone()) },
                phoneLists = snapshot.lists.size,
                phoneTasks = snapshot.tasks.size,
            )
        } catch (e: BackupFileException) {
            _messages.send(e.message ?: "This file can't be imported")
        }
    }

    fun cancelImport() {
        _pending.value = null
    }

    fun confirmImport(mode: ImportMode) {
        val pending = _pending.value ?: return
        _pending.value = null
        run(if (mode == ImportMode.MERGE) "Merging…" else "Saving a safety copy, then replacing…") {
            try {
                _messages.send(describe(manager.importBackup(pending.data, mode)))
            } catch (e: SafetyBackupException) {
                _messages.send(e.message ?: "Nothing was replaced")
            }
        }
    }

    private fun describe(report: ImportReport): String {
        val r = report.result
        return when (report.mode) {
            ImportMode.REPLACE -> "Replaced: ${count(r.listsAdded, "list")} and ${count(r.tasksAdded, "task")}. " +
                "Safety copy: ${report.safetyBackup}"
            ImportMode.MERGE -> {
                val parts = listOfNotNull(
                    r.listsAdded.takeIf { it > 0 }?.let { "${count(it, "list")} added" },
                    r.listsCombined.takeIf { it > 0 }?.let { "${count(it, "list")} combined" },
                    r.tasksAdded.takeIf { it > 0 }?.let { "${count(it, "task")} added" },
                    (r.listsUpdated + r.tasksUpdated).takeIf { it > 0 }?.let { "$it updated" },
                )
                if (parts.isEmpty()) "Merged: the phone already had everything in this backup" else "Merged: " + parts.joinToString(", ")
            }
        }
    }

    private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

    /** Runs one backup action at a time, showing [label] meanwhile; unexpected errors become a message. */
    private fun run(label: String, block: suspend () -> Unit) {
        if (_busy.value != null) return
        _busy.value = label
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                _messages.send("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _busy.value = null
            }
        }
    }
}
