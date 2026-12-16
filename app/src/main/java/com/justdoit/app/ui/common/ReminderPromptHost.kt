package com.justdoit.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.reminders.ReminderPrompt
import com.justdoit.app.ui.theme.JustDoItTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class RemindersViewModel @Inject constructor(
    private val prompt: ReminderPrompt,
    val settings: SettingsStore,
) : ViewModel() {
    val showPrompt: StateFlow<Boolean> = prompt.show

    /** Once the explanation was answered, a "reminders are off" banner replaces it. */
    val promptShown: StateFlow<Boolean> =
        settings.notificationPromptShown.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun answered() {
        viewModelScope.launch { prompt.answered() }
    }
}

/**
 * The explanation shown after the first task is saved, then Android's permission dialog. Lives
 * above every screen (in the activity).
 */
@Composable
fun ReminderPromptHost(viewModel: RemindersViewModel = hiltViewModel()) {
    val show by viewModel.showPrompt.collectAsStateWithLifecycle()
    val access = rememberNotificationAccess(viewModel.settings)
    // Allowed meanwhile (e.g. in system settings): nothing to explain any more.
    if (show && access.enabled) LaunchedEffect(Unit) { viewModel.answered() }
    if (!show || access.enabled) return
    AlertDialog(
        onDismissRequest = viewModel::answered,
        icon = { Icon(AppIcons.Schedule, contentDescription = null) },
        title = { Text("Get reminded on time") },
        text = {
            Text(
                "JUST DO IT sends a notification at each task's due time, and once a day a " +
                    "summary of what's due today and anything overdue. Android will ask you to allow notifications.",
            )
        },
        confirmButton = {
            TextButton(onClick = { viewModel.answered(); access.turnOn() }) { Text("Continue") }
        },
        dismissButton = { TextButton(onClick = viewModel::answered) { Text("Not now") } },
    )
}

/** Shown on the main screen while notifications are off, after the explanation was answered. */
@Composable
fun RemindersOffBanner(viewModel: RemindersViewModel = hiltViewModel()) {
    val promptShown by viewModel.promptShown.collectAsStateWithLifecycle()
    val access = rememberNotificationAccess(viewModel.settings)
    if (!promptShown || access.enabled) return
    Surface(
        // A warning, in amber: coral is only for overdue dates and deleting.
        color = JustDoItTheme.brandColors.warningContainer,
        contentColor = JustDoItTheme.brandColors.onWarningContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(AppIcons.NotificationsOff, contentDescription = null)
            Text("Reminders are off", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = access.turnOn) { Text("Turn on") }
        }
    }
}
