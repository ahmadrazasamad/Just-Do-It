package com.justdoit.app.ui.main

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.justdoit.app.data.TextCheck
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DuePickerDialogDate
import com.justdoit.app.ui.common.DuePickerDialogTime
import com.justdoit.app.ui.common.ListMenuItems
import com.justdoit.app.ui.common.ListMenuMaxHeight
import com.justdoit.app.ui.common.ScrollToSelected
import com.justdoit.app.ui.common.counterText
import com.justdoit.app.ui.common.limitInput
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.common.rememberOpenAfterKeyboard
import com.justdoit.app.ui.common.suggestedDialTime
import com.justdoit.app.ui.theme.JustDoItTheme
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** What quick add hands over to the full edit screen ("expand"). */
data class QuickAddDraft(val title: String, val listId: Long, val date: LocalDate, val time: LocalTime?)

/**
 * Quick add: title, a date chip (today), a time chip (empty, must be picked) and the list.
 * Save stays disabled, with a hint, until there's a title and a time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAddSheet(
    lists: List<ListEntity>,
    initialList: ListEntity,
    today: LocalDate,
    onSave: (title: String, listId: Long, date: LocalDate, time: LocalTime) -> Unit,
    onExpand: (QuickAddDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val format = rememberDueFormat()
    var title by rememberSaveable { mutableStateOf("") }
    var date by rememberSaveable { mutableStateOf(today) }
    var time by rememberSaveable { mutableStateOf<LocalTime?>(null) }
    var listId by rememberSaveable { mutableStateOf(initialList.id) }
    var pickDate by rememberSaveable { mutableStateOf(false) }
    var pickTime by rememberSaveable { mutableStateOf(false) }
    var pickList by rememberSaveable { mutableStateOf(false) }
    val list = lists.firstOrNull { it.id == listId } ?: initialList

    val titleCheck = TextRules.checkTitle(title)
    val hint = when {
        titleCheck !is TextCheck.Valid -> "Type a title"
        time == null -> "Pick a time"
        else -> null
    }
    val inPast = time?.let { date.atTime(it) < LocalDateTime.now() } == true

    // A second tap on Save (or Done) before the sheet closes must not add the task twice.
    var saved by remember { mutableStateOf(false) }
    fun save() {
        if (saved) return
        val checked = titleCheck as? TextCheck.Valid ?: return
        val due = time ?: return
        saved = true
        onSave(checked.text, list.id, date, due)
    }

    // Closing (swipe down, tapping outside, Back) asks first only if something was typed; an
    // empty sheet just closes. The sheet checks this before every attempt to hide it.
    var askDiscard by rememberSaveable { mutableStateOf(false) }
    val typed by rememberUpdatedState(title.isNotBlank())
    // Opens fully (no half-open step), so the keyboard and the fields are visible at once.
    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
        confirmValueChange = { value ->
            if (value == SheetValue.Hidden && typed) {
                askDiscard = true
                false
            } else {
                true
            }
        },
    )
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    // Back reports a dismiss even when the sheet refused to hide: then it's waiting for the answer.
    ModalBottomSheet(onDismissRequest = { if (!typed) onDismiss() }, sheetState = sheetState) {
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("New task", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = { onExpand(QuickAddDraft(title, list.id, date, time)) }) {
                    Icon(AppIcons.OpenInFull, contentDescription = "Open full editor", modifier = Modifier.size(20.dp))
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = limitInput(it.replace('\n', ' '), TextRules.TITLE_MAX) },
                placeholder = { Text("What do you need to do?") },
                supportingText = { Text(counterText(title, TextRules.TITLE_MAX)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (hint == null) save() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AssistChip(
                    onClick = { pickDate = true },
                    label = { Text(format.date(date, today)) },
                    leadingIcon = { Icon(Icons.Filled.DateRange, contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
                )
                AssistChip(
                    onClick = { pickTime = true },
                    label = { Text(time?.let(format::time) ?: "Set time") },
                    leadingIcon = { Icon(AppIcons.Schedule, contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
                )
                // The list: a drop-down that hangs from the chip (above it when there's no room
                // below), about five lists tall, scrolling past that. The keyboard goes first.
                Box {
                    val openListMenu = rememberOpenAfterKeyboard { pickList = true }
                    AssistChip(
                        onClick = openListMenu,
                        label = { Text(list.name, maxLines = 1) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, Modifier.size(AssistChipDefaults.IconSize)) },
                    )
                    val scroll = rememberScrollState()
                    ScrollToSelected(pickList, lists, listId, scroll)
                    DropdownMenu(
                        expanded = pickList,
                        onDismissRequest = { pickList = false },
                        scrollState = scroll,
                        modifier = Modifier.heightIn(max = ListMenuMaxHeight).widthIn(min = 200.dp, max = 280.dp),
                    ) {
                        ListMenuItems(lists, listId) { listId = it.id; pickList = false }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = hint ?: if (inPast) "This time has passed: the task will show as overdue" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hint == null && inPast) JustDoItTheme.brandColors.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                Button(onClick = ::save, enabled = hint == null) { Text("Save") }
            }
        }
    }

    if (askDiscard) {
        AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("Discard this task?") },
            text = { Text("What you typed will be lost.") },
            confirmButton = {
                TextButton(onClick = { askDiscard = false; onDismiss() }) { Text("Discard", color = JustDoItTheme.brandColors.overdue) }
            },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep editing") } },
        )
    }
    if (pickDate) DuePickerDialogDate(initial = date, onPicked = { date = it }, onDismiss = { pickDate = false })
    if (pickTime) DuePickerDialogTime(initial = time ?: suggestedDialTime(), onPicked = { time = it }, onDismiss = { pickTime = false })
}
