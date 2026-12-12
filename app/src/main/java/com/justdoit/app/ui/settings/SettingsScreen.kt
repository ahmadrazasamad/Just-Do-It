package com.justdoit.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.settings.ThemeChoice
import com.justdoit.app.data.settings.ThemeSetting
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.data.settings.SummarySettings
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DuePickerDialogTime
import com.justdoit.app.ui.common.openNotificationSettings
import com.justdoit.app.ui.common.rememberBatteryUnrestricted
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.common.rememberNotificationAccess
import com.justdoit.app.ui.theme.JustDoItTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalTime
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    val settings: SettingsStore,
    private val themeSetting: ThemeSetting,
) : ViewModel() {
    val summary: StateFlow<SummarySettings> =
        settings.summary.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SummarySettings())
    val theme: StateFlow<ThemeChoice> = themeSetting.choice
    val trashAutoEmpty: StateFlow<Boolean> =
        settings.trashAutoEmpty.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setTheme(choice: ThemeChoice) = themeSetting.set(choice)

    fun setTrashAutoEmpty(enabled: Boolean) {
        viewModelScope.launch { settings.setTrashAutoEmpty(enabled) }
    }

    fun setSummaryEnabled(enabled: Boolean) {
        viewModelScope.launch { settings.setSummaryEnabled(enabled) }
    }

    fun setSummaryTime(time: LocalTime) {
        viewModelScope.launch { settings.setSummaryTime(time) }
    }
}

/** Settings: Appearance, Reminders and Trash so far; Phase 7 adds the rest. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onBatteryHelp: () -> Unit, onTrash: () -> Unit) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val trashAutoEmpty by viewModel.trashAutoEmpty.collectAsStateWithLifecycle()
    var pickTheme by rememberSaveable { mutableStateOf(false) }
    var pickAutoEmpty by rememberSaveable { mutableStateOf(false) }
    val access = rememberNotificationAccess(viewModel.settings)
    val unrestricted = rememberBatteryUnrestricted()
    val format = rememberDueFormat()
    val context = LocalContext.current
    var pickTime by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = { Text("Settings") },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState()),
        ) {
            SectionTitle("Appearance")
            ListItem(
                onClick = { pickTheme = true },
                leadingContent = { Icon(AppIcons.BrightnessMedium, contentDescription = null) },
                supportingContent = { Text(theme.label) },
            ) { Text("Theme") }

            SectionTitle("Reminders")

            ListItem(
                onClick = { if (access.enabled) openNotificationSettings(context) else access.turnOn() },
                leadingContent = {
                    Icon(if (access.enabled) Icons.Filled.Notifications else AppIcons.NotificationsOff, contentDescription = null)
                },
                supportingContent = {
                    if (access.enabled) {
                        Text("On: a reminder at each task's due time")
                    } else {
                        Text("Off: tap to turn on. Tasks won't remind you.", color = JustDoItTheme.brandColors.overdue)
                    }
                },
            ) { Text("Notifications") }

            // A plain clickable row: the "checked" ListItem would also tint the whole row while on.
            ListItem(
                onClick = { viewModel.setSummaryEnabled(!summary.enabled) },
                modifier = Modifier.semantics {
                    role = Role.Switch
                    toggleableState = ToggleableState(summary.enabled)
                },
                leadingContent = { Icon(AppIcons.Schedule, contentDescription = null) },
                supportingContent = { Text("One notification a day with what's due today and anything overdue (none when there's nothing)") },
                trailingContent = { Switch(checked = summary.enabled, onCheckedChange = null) },
            ) { Text("Daily summary") }

            ListItem(
                onClick = { pickTime = true },
                enabled = summary.enabled,
                leadingContent = { Spacer(Modifier.size(24.dp)) },
                supportingContent = { Text(format.time(summary.time)) },
            ) { Text("Summary time") }

            ListItem(
                onClick = onBatteryHelp,
                leadingContent = { Icon(AppIcons.BatteryAlert, contentDescription = null) },
                supportingContent = {
                    if (unrestricted) {
                        Text("Unrestricted: reminders arrive on time")
                    } else {
                        Text("Optimized: Samsung may delay reminders. Tap for help.", color = JustDoItTheme.brandColors.overdue)
                    }
                },
            ) { Text("Battery usage") }

            SectionTitle("Trash")
            ListItem(
                onClick = onTrash,
                leadingContent = { Icon(Icons.Filled.Delete, contentDescription = null) },
                supportingContent = { Text("Restore deleted tasks and lists, or delete them for good") },
            ) { Text("Open Trash") }
            ListItem(
                onClick = { pickAutoEmpty = true },
                leadingContent = { Icon(AppIcons.DeleteForever, contentDescription = null) },
                supportingContent = { Text(autoEmptyLabel(trashAutoEmpty)) },
            ) { Text("Empty Trash automatically") }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (pickTheme) {
        ChoiceDialog(
            title = "Theme",
            options = ThemeChoice.entries.map { it to it.label },
            selected = theme,
            onPick = { viewModel.setTheme(it); pickTheme = false },
            onDismiss = { pickTheme = false },
        )
    }

    if (pickAutoEmpty) {
        ChoiceDialog(
            title = "Empty Trash automatically",
            options = listOf(true to autoEmptyLabel(true), false to autoEmptyLabel(false)),
            selected = trashAutoEmpty,
            onPick = { viewModel.setTrashAutoEmpty(it); pickAutoEmpty = false },
            onDismiss = { pickAutoEmpty = false },
            note = "Only items in Trash are ever deleted automatically. Active and completed tasks are never touched.",
        )
    }

    if (pickTime) {
        DuePickerDialogTime(
            initial = summary.time,
            onPicked = viewModel::setSummaryTime,
            onDismiss = { pickTime = false },
            title = "Summary time",
        )
    }
}

private fun autoEmptyLabel(enabled: Boolean): String =
    if (enabled) "After ${TaskRepository.TRASH_KEEP_DAYS} days" else "Never"

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp).semantics { heading() },
    )
}

/** A dialog with radio buttons; picking one closes it. */
@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit,
    onDismiss: () -> Unit,
    note: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup()) {
                options.forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .selectable(selected = value == selected, onClick = { onPick(value) }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = value == selected, onClick = null)
                        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 16.dp))
                    }
                }
                if (note != null) {
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
