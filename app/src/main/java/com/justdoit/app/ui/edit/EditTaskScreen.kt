package com.justdoit.app.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.TextRules
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DuePickerDialogDate
import com.justdoit.app.ui.common.DuePickerDialogTime
import com.justdoit.app.ui.common.ListDropdownField
import com.justdoit.app.ui.common.RepeatText
import com.justdoit.app.ui.common.RingCheckbox
import com.justdoit.app.ui.common.counterText
import com.justdoit.app.ui.common.limitInput
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.common.suggestedDialTime
import com.justdoit.app.ui.theme.JustDoItTheme
import kotlinx.coroutines.flow.collectLatest
import java.time.LocalDate
import java.time.LocalDateTime

/** The full edit screen: title, note, list, date, time and repeat. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditTaskScreen(viewModel: EditTaskViewModel, onClose: () -> Unit) {
    val form by viewModel.form.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val loaded by viewModel.loaded.collectAsStateWithLifecycle()
    val closed by viewModel.closed.collectAsStateWithLifecycle()
    val busy by viewModel.busy.collectAsStateWithLifecycle()
    val gone by viewModel.gone.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    // A refused save or delete is explained here, and the screen stays open.
    LaunchedEffect(viewModel) { viewModel.errors.collectLatest { snackbar.showSnackbar(it, withDismissAction = true) } }
    val format = rememberDueFormat()
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var pickRepeat by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(closed) { if (closed) onClose() }

    val back = { if (viewModel.hasChanges) askDiscard = true else onClose() }
    BackHandler(onBack = back)

    val hint = form.hint
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = { Text(if (viewModel.taskId == null) "New task" else "Edit task") },
                actions = actions@{
                    if (gone != null) return@actions
                    if (viewModel.taskId != null) {
                        IconButton(onClick = viewModel::delete, enabled = !busy) {
                            Icon(Icons.Filled.Delete, contentDescription = "Move to Trash", tint = JustDoItTheme.brandColors.overdue.copy(alpha = if (busy) 0.38f else 1f))
                        }
                    }
                    TextButton(onClick = viewModel::save, enabled = loaded && hint == null && !busy) { Text("Save") }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        gone?.let { reason ->
            Box(Modifier.fillMaxSize().padding(padding).padding(32.dp), contentAlignment = Alignment.Center) {
                Text(reason, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            }
            return@Scaffold
        }
        if (!loaded) return@Scaffold
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = form.title,
                onValueChange = { viewModel.update(form.copy(title = limitInput(it.replace('\n', ' '), TextRules.TITLE_MAX))) },
                label = { Text("Title") },
                supportingText = { Text(counterText(form.title, TextRules.TITLE_MAX)) },
                maxLines = 4,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = form.note,
                onValueChange = { viewModel.update(form.copy(note = limitInput(it, TextRules.NOTE_MAX))) },
                label = { Text("Note") },
                supportingText = { Text(counterText(form.note, TextRules.NOTE_MAX)) },
                minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            // The list: a drop-down that hangs under the field (see ListDropdownField).
            ListDropdownField(
                lists = lists,
                selectedId = form.listId,
                onPick = { viewModel.update(form.copy(listId = it.id)) },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { pickDate = true }, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.DateRange, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(format.date(form.date, LocalDate.now()))
                }
                OutlinedButton(onClick = { pickTime = true }, modifier = Modifier.weight(1f)) {
                    Icon(AppIcons.Schedule, contentDescription = null, modifier = Modifier.padding(end = 8.dp))
                    Text(form.time?.let(format::time) ?: "Set time")
                }
            }

            OutlinedButton(
                onClick = { pickRepeat = true },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(AppIcons.Repeat, contentDescription = null, modifier = Modifier.padding(end = 12.dp))
                Column(Modifier.weight(1f)) {
                    Text(RepeatText.describe(form.repeat, form.repeatDate, LocalConfiguration.current.locales[0]), style = MaterialTheme.typography.bodyLarge)
                    if (form.repeat.repeats) {
                        Text(
                            "If I miss some: " + RepeatText.ifMissed(form.repeat.ifMissed).replaceFirstChar { it.lowercase() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // A finished task never shows as overdue.
            val inPast = !form.finished && form.time?.let { form.date.atTime(it) < LocalDateTime.now() } == true
            Text(
                text = hint ?: if (inPast) "This time has passed: the task will show as overdue" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (hint == null && inPast) JustDoItTheme.brandColors.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Last in the form. Like the other fields it changes only the form; Save applies it.
            if (viewModel.taskId != null) {
                FinishedCheckbox(
                    finished = form.finished,
                    enabled = !busy,
                    onChange = { viewModel.update(form.copy(finished = it)) },
                )
            }
        }
    }

    if (pickDate) DuePickerDialogDate(initial = form.date, onPicked = { if (it != form.date) viewModel.update(form.copy(date = it, anchor = null)) }, onDismiss = { pickDate = false })
    if (pickTime) {
        DuePickerDialogTime(
            initial = form.time ?: suggestedDialTime(),
            onPicked = { viewModel.update(form.copy(time = it)) },
            onDismiss = { pickTime = false },
        )
    }
    if (pickRepeat) {
        RepeatDialog(
            initial = form.repeat,
            due = form.repeatDate,
            onDone = { choice ->
                if (choice != form.repeat) viewModel.update(form.copy(repeat = choice, anchor = null))
                pickRepeat = false
            },
            onDismiss = { pickRepeat = false },
        )
    }
    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("What you changed here won't be saved.") },
            confirmButton = { TextButton(onClick = { askDiscard = false; onClose() }) { Text("Discard", color = JustDoItTheme.brandColors.overdue) } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep editing") } },
        )
    }
}

/**
 * "Task finished?": the whole row is the checkbox, shaped like the Repeat button above it.
 * A field like the others: ticked ("Task finished!"), Save completes the task; un-ticked on a
 * finished task, Save makes it active again.
 */
@Composable
private fun FinishedCheckbox(finished: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val shape = ButtonDefaults.outlinedShape
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.38f)
            .clip(shape)
            .border(ButtonDefaults.outlinedButtonBorder(enabled = true), shape)
            .toggleable(value = finished, enabled = enabled, role = Role.Checkbox, onValueChange = onChange)
            .padding(start = 4.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RingCheckbox(checked = finished, onCheckedChange = null, contentDescription = null)
        Text(
            if (finished) "Task finished!" else "Task finished?",
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}
