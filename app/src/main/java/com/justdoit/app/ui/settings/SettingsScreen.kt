package com.justdoit.app.ui.settings

import com.justdoit.app.devtools.DevToolsEntryPoint
import dagger.hilt.android.EntryPointAccessors
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import android.content.ActivityNotFoundException
import android.content.Context
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.speech.VoiceCheck
import com.justdoit.app.speech.VoiceInfo
import com.justdoit.app.ui.logo.FullLogo
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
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
    @ApplicationContext private val context: Context,
    val settings: SettingsStore,
    private val themeSetting: ThemeSetting,
    private val repo: TaskRepository,
) : ViewModel() {
    val lists: StateFlow<List<ListEntity>> =
        repo.observeLists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val readAloud: StateFlow<Boolean> =
        settings.readAloud.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _voice = MutableStateFlow<VoiceInfo?>(null)

    /** What the phone's voices can read (null while checking). */
    val voice: StateFlow<VoiceInfo?> = _voice.asStateFlow()

    init {
        viewModelScope.launch { _voice.value = VoiceCheck.check(context) }
    }

    fun setReadAloud(enabled: Boolean) {
        viewModelScope.launch { settings.setReadAloud(enabled) }
    }

    fun setDefaultList(listId: Long) {
        viewModelScope.launch { repo.setDefaultList(listId) }
    }

    val versionName: String = try {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    } catch (_: Exception) {
        ""
    }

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

/** Settings: appearance, lists, reminders, backup, Trash and About. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    backup: BackupViewModel,
    onBack: () -> Unit,
    onBatteryHelp: () -> Unit,
    onTrash: () -> Unit,
) {
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val readAloud by viewModel.readAloud.collectAsStateWithLifecycle()
    val voice by viewModel.voice.collectAsStateWithLifecycle()
    var pickDefault by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(backup) { backup.messages.collect { snackbar.showSnackbar(it, withDismissAction = true) } }
    LaunchedEffect(backup) {
        backup.launch.collect { intent ->
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                snackbar.showSnackbar("No app on this phone can receive the file")
            }
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { backup.refresh() }
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val trashAutoEmpty by viewModel.trashAutoEmpty.collectAsStateWithLifecycle()
    var pickTheme by rememberSaveable { mutableStateOf(false) }
    var pickAutoEmpty by rememberSaveable { mutableStateOf(false) }
    val access = rememberNotificationAccess(viewModel.settings)
    val unrestricted = rememberBatteryUnrestricted()
    val format = rememberDueFormat()
    var pickTime by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = { Text("Settings") },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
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

            SectionTitle("Lists")
            ListItem(
                onClick = { pickDefault = true },
                leadingContent = { Icon(Icons.Filled.Star, contentDescription = null) },
                supportingContent = { Text(lists.firstOrNull { it.isDefault }?.name.orEmpty() + " · tasks you quick-add from All Tasks go here") },
            ) { Text("Default list") }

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

            ListItem(
                onClick = { viewModel.setReadAloud(!readAloud) },
                modifier = Modifier.semantics {
                    role = Role.Switch
                    toggleableState = ToggleableState(readAloud)
                },
                leadingContent = { Icon(AppIcons.RecordVoiceOver, contentDescription = null) },
                supportingContent = {
                    Column {
                        Text("Each reminder is also spoken (\"Reminder: Turn off geyser\"), and the daily summary with a word of encouragement. Never over other sound, and not on silent, vibrate or Do Not Disturb.")
                        if (readAloud) {
                            when (voice) {
                                VoiceInfo.NO_URDU -> Text(
                                    "Your phone has no Urdu voice, so a reminder with an Urdu title says \"You have a reminder\" instead of the title.",
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                VoiceInfo.NO_ENGINE -> Text(
                                    "Your phone has no text-to-speech voice, so nothing can be read aloud. Install one (e.g. Speech Services by Google).",
                                    color = JustDoItTheme.brandColors.overdue,
                                )
                                VoiceInfo.ALL_GOOD, null -> Unit
                            }
                        }
                    }
                },
                trailingContent = { Switch(checked = readAloud, onCheckedChange = null) },
            ) { Text("Read reminders aloud") }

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

            BackupSection(backup, format)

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

            // Debug builds: test-data buttons. The release build shows nothing here.
            val devTools = remember {
                EntryPointAccessors.fromApplication(context.applicationContext, DevToolsEntryPoint::class.java).devTools()
            }
            devTools.SettingsSection()

            SectionTitle("About")
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                FullLogo(Modifier.fillMaxWidth(0.55f))
                Spacer(Modifier.size(12.dp))
                Text("Version ${viewModel.versionName}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.size(24.dp))
        }
    }

    if (pickDefault && lists.isNotEmpty()) {
        ChoiceDialog(
            title = "Default list",
            options = lists.map { it.id to it.name },
            selected = lists.firstOrNull { it.isDefault }?.id ?: -1L,
            onPick = { viewModel.setDefaultList(it); pickDefault = false },
            onDismiss = { pickDefault = false },
        )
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
internal fun SectionTitle(text: String) {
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
