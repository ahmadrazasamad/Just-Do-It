package com.justdoit.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.backup.ImportMode
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DueFormat
import com.justdoit.app.ui.common.countOf
import com.justdoit.app.ui.common.countsOf
import com.justdoit.app.ui.theme.JustDoItTheme
import com.justdoit.app.ui.theme.inHeadingFont
import java.time.LocalDateTime

/** Settings → Backup: folder, back up now, share, monthly reminder, export and import. */
@Composable
fun BackupSection(viewModel: BackupViewModel, format: DueFormat) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val pending by viewModel.pendingImport.collectAsStateWithLifecycle()
    var confirmReplace by rememberSaveable { mutableStateOf(false) }
    val idle = busy == null

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(viewModel::chooseFolder)
    }
    val exportJson = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let(viewModel::exportJson)
    }
    val exportCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let(viewModel::exportCsv)
    }
    val pickImport = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(viewModel::pickImport)
    }

    SectionTitle("Backup")
    busy?.let {
        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
    }

    ListItem(
        onClick = { pickFolder.launch(null) },
        enabled = idle,
        leadingContent = { Icon(AppIcons.Folder, contentDescription = null) },
        supportingContent = {
            when {
                ui.folderLost -> Text("The app can't reach this folder any more. Tap to pick it again.", color = JustDoItTheme.brandColors.warning)
                ui.folderChosen -> Text(ui.folderName ?: "Chosen")
                else -> Text("Not chosen yet. Tap to pick a folder, e.g. Documents › JustDoIt Backups. Backups there stay if the app is uninstalled.")
            }
        },
    ) { Text("Backup folder") }

    ListItem(
        onClick = viewModel::backUpNow,
        enabled = idle && ui.folderChosen,
        leadingContent = { Icon(AppIcons.Backup, contentDescription = null) },
        supportingContent = {
            Text(
                "Last backup: " + (ui.lastBackupAt?.let { stamp(it, format, viewModel) } ?: "none yet") +
                    ". A backup is made every day when something changed; the last 14 days and the first of every month are kept.",
            )
        },
    ) { Text("Back up now") }

    ListItem(
        onClick = viewModel::share,
        enabled = idle && ui.folderChosen,
        leadingContent = { Icon(Icons.Filled.Share, contentDescription = null) },
        supportingContent = { Text("Send the latest backup to Google Drive, email or your PC, so it's safe if the phone isn't") },
    ) { Text("Share latest backup") }

    ListItem(
        onClick = { viewModel.setMonthlyReminder(!ui.monthlyReminder) },
        modifier = Modifier.semantics {
            role = Role.Switch
            toggleableState = ToggleableState(ui.monthlyReminder)
        },
        leadingContent = { Spacer(Modifier.size(24.dp)) },
        supportingContent = { Text("Once a month, a reminder to copy your backup off the phone") },
        trailingContent = { Switch(checked = ui.monthlyReminder, onCheckedChange = null) },
    ) { Text("Monthly reminder") }

    ListItem(
        onClick = { exportJson.launch("JustDoIt-export-${viewModel.today()}.json") },
        enabled = idle,
        leadingContent = { Icon(AppIcons.Download, contentDescription = null) },
        supportingContent = { Text("A full copy (lists, tasks, completed and Trash) that you can import later") },
    ) { Text("Export backup file") }

    ListItem(
        onClick = { exportCsv.launch("JustDoIt-tasks-${viewModel.today()}.csv") },
        enabled = idle,
        leadingContent = { Icon(AppIcons.Table, contentDescription = null) },
        supportingContent = { Text("A table for Excel or Google Sheets (for reading, not for importing)") },
    ) { Text("Export for Excel (CSV)") }

    ListItem(
        onClick = { pickImport.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
        enabled = idle,
        leadingContent = { Icon(AppIcons.Upload, contentDescription = null) },
        supportingContent = { Text("From a JUST DO IT backup file: merge it with your tasks, or replace them") },
    ) { Text("Import backup file") }

    Text(
        "Android also backs the app up to your Google account. That copy can't be seen in Google Drive and only comes " +
            "back when you reinstall the app or set up a phone, so the backup folder and \"Share latest backup\" are your main backups.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 56.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
    )

    pending?.let { import ->
        val data = import.data
        val from = import.exportedAt?.let { " from ${stamp(it, format, viewModel)}" }.orEmpty()
        if (!confirmReplace) {
            AlertDialog(
                onDismissRequest = viewModel::cancelImport,
                title = { Text("Import this backup?") },
                text = {
                    Column {
                        Text(
                            backupContentsText(data.lists.size, data.activeTasks, data.completedTasks, data.trashedTasks, from),
                        )
                        Spacer(Modifier.size(12.dp))
                        Text("Merge", style = MaterialTheme.typography.titleSmall.inHeadingFont())
                        Text("Adds what the phone doesn't have. For a task or list on both, the more recently changed one wins. Nothing on the phone is removed.")
                        Spacer(Modifier.size(8.dp))
                        Text("Replace", style = MaterialTheme.typography.titleSmall.inHeadingFont())
                        Text("Your lists and tasks become exactly the backup's. A safety copy of your current tasks is saved first.")
                    }
                },
                confirmButton = { TextButton(onClick = { viewModel.confirmImport(ImportMode.MERGE) }) { Text("Merge") } },
                dismissButton = {
                    Column {
                        TextButton(onClick = { confirmReplace = true }) { Text("Replace…", color = JustDoItTheme.brandColors.overdue) }
                        TextButton(onClick = viewModel::cancelImport) { Text("Cancel") }
                    }
                },
            )
        } else {
            val canReplace = ui.folderChosen && !ui.folderLost
            AlertDialog(
                onDismissRequest = { confirmReplace = false },
                title = { Text("Replace all your tasks?") },
                text = {
                    if (canReplace) {
                        Text(
                            "Everything on the phone now (${countOf(import.phoneLists, "list")} and ${countOf(import.phoneTasks, "task")}, " +
                                "including completed and Trash) is replaced by the backup$from.\n\n" +
                                "First, a safety copy is saved in ${ui.folderName ?: "the backup folder"} as \"JustDoIt-before-replace-…\". " +
                                "If that copy can't be saved, nothing is replaced.",
                        )
                    } else {
                        Text("Replace first saves a safety copy of your current tasks in the backup folder. Pick a backup folder first (in this Backup section), then import again.")
                    }
                },
                confirmButton = {
                    if (canReplace) {
                        TextButton(onClick = { confirmReplace = false; viewModel.confirmImport(ImportMode.REPLACE) }) {
                            Text("Replace", color = JustDoItTheme.brandColors.overdue)
                        }
                    } else {
                        TextButton(onClick = { confirmReplace = false; viewModel.cancelImport(); pickFolder.launch(null) }) { Text("Pick folder") }
                    }
                },
                dismissButton = { TextButton(onClick = { confirmReplace = false }) { Text("Back") } },
            )
        }
    }
}

private fun stamp(at: LocalDateTime, format: DueFormat, viewModel: BackupViewModel): String =
    "${format.date(at.toLocalDate(), viewModel.today())}, ${format.time(at.toLocalTime())}"

/**
 * What a backup holds, naming only the kinds of task it has: "The backup has 2 lists and
 * 5 tasks: 4 active and 1 completed." or "…and 3 tasks: 3 deleted." ([from] is " from …" or "").
 */
internal fun backupContentsText(lists: Int, active: Int, completed: Int, trashed: Int, from: String = ""): String {
    val total = active + completed + trashed
    val kinds = if (total == 0) "" else ": " + countsOf(listOf(active to "active", completed to "completed", trashed to "deleted"), noun = "")
    return "The backup$from has ${countOf(lists, "list")} and ${countOf(total, "task")}$kinds."
}

