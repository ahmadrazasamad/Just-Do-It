package com.justdoit.app.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.justdoit.app.ui.common.ListPickerDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.TextRules
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DuePickerDialogDate
import com.justdoit.app.ui.common.DuePickerDialogTime
import com.justdoit.app.ui.common.RepeatText
import com.justdoit.app.ui.common.counterText
import com.justdoit.app.ui.common.limitInput
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.common.suggestedDialTime
import com.justdoit.app.ui.theme.JustDoItTheme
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
    val format = rememberDueFormat()
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    var listMenu by rememberSaveable { mutableStateOf(false) }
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
                actions = {
                    if (viewModel.taskId != null) {
                        IconButton(onClick = viewModel::delete, enabled = !busy) {
                            Icon(Icons.Filled.Delete, contentDescription = "Move to Trash", tint = JustDoItTheme.brandColors.overdue.copy(alpha = if (busy) 0.38f else 1f))
                        }
                    }
                    TextButton(onClick = viewModel::save, enabled = loaded && hint == null && !busy) { Text("Save") }
                },
            )
        },
    ) { padding ->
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

            val list = lists.firstOrNull { it.id == form.listId }
            // The list: tapping the field opens a dialog with every list (not a small menu over
            // the form, which covered the fields below it).
            Box {
                OutlinedTextField(
                    value = list?.name ?: "",
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("List") },
                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Box(
                    Modifier
                        .matchParentSize()
                        .clickable(onClickLabel = "Choose list", role = Role.Button) { listMenu = true }
                        .semantics { contentDescription = "List: ${list?.name.orEmpty()}" },
                )
            }
            if (listMenu) {
                ListPickerDialog(
                    lists = lists,
                    selectedId = form.listId,
                    onPick = {
                        viewModel.update(form.copy(listId = it.id))
                        listMenu = false
                    },
                    onDismiss = { listMenu = false },
                )
            }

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
                    Text(RepeatText.describe(form.repeat, form.repeatDate), style = MaterialTheme.typography.bodyLarge)
                    if (form.repeat.repeats) {
                        Text(
                            "If I miss some: " + RepeatText.ifMissed(form.repeat.ifMissed).replaceFirstChar { it.lowercase() },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            val inPast = form.time?.let { form.date.atTime(it) < LocalDateTime.now() } == true
            Text(
                text = hint ?: if (inPast) "This time has passed: the task will show as overdue" else "",
                style = MaterialTheme.typography.bodySmall,
                color = if (hint == null && inPast) JustDoItTheme.brandColors.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
            confirmButton = { TextButton(onClick = { askDiscard = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep editing") } },
        )
    }
}
