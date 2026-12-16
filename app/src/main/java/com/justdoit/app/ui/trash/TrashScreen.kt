package com.justdoit.app.ui.trash

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.trash.TrashTexts
import com.justdoit.app.trash.deleteForeverText
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DueFormat
import com.justdoit.app.ui.common.RepeatChoice
import com.justdoit.app.ui.common.RepeatText
import com.justdoit.app.ui.common.ShowMessages
import com.justdoit.app.ui.common.TaskCard
import com.justdoit.app.ui.common.countOf
import com.justdoit.app.ui.common.number
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.theme.JustDoItTheme
import com.justdoit.app.ui.theme.inHeadingFont
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** What a "Delete forever" confirmation is about. Kept across rotation ([ConfirmSaver]). */
private sealed interface Confirm {
    data class Tasks(val ids: List<Long>, val title: String?, val completed: Int) : Confirm
    data class Group(val listId: Long) : Confirm
    data object Empty : Confirm
}

private val ConfirmSaver = listSaver<Confirm?, Any>(
    save = { confirm ->
        when (confirm) {
            null -> emptyList()
            is Confirm.Tasks -> listOf("tasks", confirm.ids.toLongArray(), confirm.title.orEmpty(), confirm.title != null, confirm.completed)
            is Confirm.Group -> listOf("group", confirm.listId)
            Confirm.Empty -> listOf("empty")
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "tasks" -> Confirm.Tasks((saved[1] as LongArray).toList(), (saved[2] as String).takeIf { saved[3] as Boolean }, saved[4] as Int)
            "group" -> Confirm.Group(saved[1] as Long)
            "empty" -> Confirm.Empty
            else -> null
        }
    },
)

/**
 * Trash. Tap a task to open it in place (details, Delete forever, Restore); long press to
 * select several. A deleted list is a group with "Restore list"; its tasks work the same way.
 * Items that expire soonest come first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(viewModel: TrashViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val selectionMode = selection.isNotEmpty()
    val snackbar = remember { SnackbarHostState() }
    var confirm by rememberSaveable(stateSaver = ConfirmSaver) { mutableStateOf<Confirm?>(null) }

    ShowMessages(viewModel.messages, snackbar, onUndo = {}) // Trash messages have no Undo
    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Filled.Close, contentDescription = "Stop selecting") } },
                    title = { Text("${number(selection.size)} selected") },
                    actions = {
                        IconButton(onClick = { viewModel.restore(selection.toList()) }) { Icon(AppIcons.Restore, contentDescription = "Restore") }
                        IconButton(onClick = {
                            val chosen = state.tasks.filter { it.id in selection }
                            confirm = Confirm.Tasks(chosen.map { it.id }, null, chosen.count { it.isCompleted })
                        }) { Icon(AppIcons.DeleteForever, contentDescription = "Delete forever", tint = JustDoItTheme.brandColors.overdue) }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                )
            } else {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = { Text("Trash", modifier = Modifier.semantics { heading() }) },
                    actions = {
                        TextButton(onClick = { confirm = Confirm.Empty }, enabled = !state.isEmpty) { Text("Empty Trash") }
                    },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                if (state.autoEmpty) {
                    "Items are permanently deleted ${TaskRepository.TRASH_KEEP_DAYS} days after they're moved to Trash."
                } else {
                    "Trash is never emptied automatically. You can change this in Settings."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (state.loaded && state.isEmpty) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CleanTrashIllustration(Modifier.widthIn(max = 260.dp).fillMaxWidth())
                        Spacer(Modifier.size(24.dp))
                        Text("Trash is empty", style = MaterialTheme.typography.titleMedium.inHeadingFont(), textAlign = TextAlign.Center)
                        Spacer(Modifier.size(4.dp))
                        Text(
                            "Tasks and lists you delete wait here, so you can get them back.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                TrashList(
                    state = state,
                    selection = selection,
                    onToggleSelect = viewModel::toggleSelection,
                    onRestore = { task -> viewModel.restore(listOf(task.id), task.title) },
                    onDeleteForever = { task -> confirm = Confirm.Tasks(listOf(task.id), task.title, if (task.isCompleted) 1 else 0) },
                    onRestoreList = viewModel::restoreList,
                    onDeleteList = { confirm = Confirm.Group(it.list.id) },
                )
            }
        }
    }

    // A group's details come from the current Trash (after a rotation, once it has loaded).
    val group = (confirm as? Confirm.Group)?.let { c -> state.entries.firstOrNull { it is TrashEntry.ListGroup && it.list.id == c.listId } as TrashEntry.ListGroup? }
    LaunchedEffect(group, state.loaded) {
        // The group went meanwhile (restored or deleted elsewhere): nothing to confirm.
        if (confirm is Confirm.Group && state.loaded && group == null) confirm = null
    }
    confirm?.takeIf { it !is Confirm.Group || group != null }?.let { current ->
        val (title, text) = when (current) {
            is Confirm.Tasks -> Pair(
                if (current.title != null) "Delete \"${current.title}\" forever?" else "Delete ${countOf(current.ids.size, "task")} forever?",
                deleteForeverText(current.ids.size, current.completed),
            )
            is Confirm.Group -> {
                val g = group!!
                // The list stays when a task deleted on its own still belongs to it.
                val kept = state.tasksKeepingList(g)
                Pair(
                    "Delete ${g.list.name} forever?",
                    if (kept == 0) {
                        deleteForeverText(g.tasks.size, g.tasks.count { it.isCompleted }, lists = 1)
                    } else {
                        deleteForeverText(g.tasks.size, g.tasks.count { it.isCompleted }) +
                            " The list stays in Trash, because ${countOf(kept, "task")} deleted on its own still belong${if (kept == 1) "s" else ""} to it."
                    },
                )
            }
            Confirm.Empty -> Pair(
                "Empty Trash?",
                deleteForeverText(state.tasks.size, state.tasks.count { it.isCompleted }, state.trashedLists),
            )
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(title, maxLines = 3, overflow = TextOverflow.Ellipsis) },
            text = { Text(text) },
            confirmButton = {
                TextButton(onClick = {
                    when (current) {
                        is Confirm.Tasks -> viewModel.deleteForever(current.ids)
                        is Confirm.Group -> viewModel.deleteListForever(group!!)
                        Confirm.Empty -> viewModel.emptyTrash()
                    }
                    confirm = null
                }) { Text(if (current == Confirm.Empty) "Empty Trash" else "Delete forever", color = JustDoItTheme.brandColors.overdue) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun TrashList(
    state: TrashUiState,
    selection: Set<Long>,
    onToggleSelect: (Long) -> Unit,
    onRestore: (TaskEntity) -> Unit,
    onDeleteForever: (TaskEntity) -> Unit,
    onRestoreList: (TrashEntry.ListGroup) -> Unit,
    onDeleteList: (TrashEntry.ListGroup) -> Unit,
) {
    val selectionMode = selection.isNotEmpty()
    val format = rememberDueFormat()
    // Which deleted list shows its tasks (at most one; closed at first: a list can hold hundreds).
    var open by rememberSaveable { mutableStateOf(emptySet<Long>()) }
    // The one task showing its details and buttons (tap again or tap another to close it).
    var expanded by rememberSaveable { mutableStateOf<Long?>(null) }
    // Selecting several (long press) closes the open task: the top bar has the buttons then.
    LaunchedEffect(selectionMode) { if (selectionMode) expanded = null }

    @Composable
    fun TaskItem(task: TaskEntity, countdown: String?, group: Long?, modifier: Modifier) {
        val inList = group != null
        TrashTaskRow(
            task = task,
            listName = if (inList) null else state.listNames[task.listId],
            countdown = countdown,
            details = TaskDetails(task, format, state.today, state.zone),
            expanded = task.id == expanded,
            selectionMode = selectionMode,
            selected = task.id in selection,
            onToggleSelect = { onToggleSelect(task.id) },
            onToggleExpand = {
                expanded = if (expanded == task.id) null else task.id
                // Only the opened task's own list stays open: other lists hide their tasks.
                open = if (group != null && group in open) setOf(group) else emptySet()
            },
            onRestore = { expanded = null; onRestore(task) },
            onDeleteForever = { onDeleteForever(task) },
            modifier = modifier,
        )
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
        state.entries.forEach { entry ->
            when (entry) {
                is TrashEntry.Single -> item(key = "task-${entry.task.id}") {
                    TaskItem(
                        task = entry.task,
                        countdown = TrashTexts.countdown(entry.trashedAt, state.today, state.zone, state.autoEmpty),
                        group = null,
                        modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp),
                    )
                }
                is TrashEntry.ListGroup -> {
                    val isOpen = entry.list.id in open
                    item(key = "list-${entry.list.id}") {
                        ListGroupCard(
                            group = entry,
                            countdown = TrashTexts.countdown(entry.trashedAt, state.today, state.zone, state.autoEmpty),
                            isOpen = isOpen,
                            onToggleOpen = {
                                // One thing open at a time: showing a list's tasks closes an open
                                // task and any other list.
                                if (isOpen) {
                                    open = open - entry.list.id
                                } else {
                                    open = setOf(entry.list.id)
                                    expanded = null
                                }
                            },
                            onRestoreList = { onRestoreList(entry) },
                            onDeleteList = { onDeleteList(entry) },
                            modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (isOpen) {
                        // The list's own tasks: each can be opened (Restore / Delete forever) or
                        // long-pressed to select several, like any task in Trash.
                        items(entry.tasks, key = { "grouped-${it.id}" }) { task ->
                            TaskItem(
                                task = task,
                                countdown = null,
                                group = entry.list.id,
                                modifier = Modifier.animateItem().padding(start = 40.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** The lines an opened task shows: its list and due date, then repeat and note. */
private data class TaskDetails(val due: String, val repeat: String?, val note: String?) {
    companion object {
        operator fun invoke(task: TaskEntity, format: DueFormat, today: LocalDate, zone: ZoneId): TaskDetails {
            val done = task.completedAt?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(it), zone) }
            val choice = RepeatChoice(task.repeatType, task.repeatInterval, task.repeatWeekdays, task.repeatIfMissed)
            return TaskDetails(
                due = if (done != null) {
                    format.doneText(task.dueDate, task.dueTime, done)
                } else {
                    "Due ${format.date(task.dueDate, today)}, ${format.time(task.dueTime)}"
                },
                repeat = if (choice.repeats) RepeatText.describe(choice, task.dueDate, format.locale) else null,
                note = task.note?.takeIf { it.isNotBlank() },
            )
        }
    }
}

/**
 * A task in Trash: a circle (or a ticked circle if it was completed) and its title. Tap opens
 * it in place with its details and Delete forever / Restore; long press selects.
 */
@Composable
private fun TrashTaskRow(
    task: TaskEntity,
    listName: String?,
    countdown: String?,
    details: TaskDetails,
    expanded: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onToggleExpand: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TaskCard(
        selectionMode = selectionMode,
        selected = selected,
        onClick = { if (selectionMode) onToggleSelect() else onToggleExpand() },
        onClickLabel = if (expanded) "Close" else "Show details, restore or delete forever",
        onLongClick = onToggleSelect,
        modifier = modifier.semantics { if (!selectionMode) stateDescription = if (expanded) "Open" else "Closed" },
        leading = {
            // Open, the card is tall: the circle stays next to the title instead of the middle.
            Box(
                Modifier.size(48.dp).align(if (expanded && !selectionMode) Alignment.Top else Alignment.CenterVertically),
                contentAlignment = Alignment.Center,
            ) {
                if (task.isCompleted) {
                    Icon(AppIcons.TaskDone, contentDescription = "Completed", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                } else {
                    Icon(AppIcons.TaskOpen, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
            }
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyLarge,
                // A completed task's title is slate gray, as on the Completed screen.
                color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = if (expanded) 4 else 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!selectionMode) {
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 8.dp).size(20.dp),
                )
            }
        }
        if (countdown != null) {
            Text(countdown, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(visible = expanded && !selectionMode, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val small = MaterialTheme.typography.bodySmall
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Spacer(Modifier.size(2.dp))
                Text(listOfNotNull(listName, details.due).joinToString(" · "), style = small, color = muted)
                details.repeat?.let { Text("Repeats: $it", style = small, color = muted) }
                details.note?.let { Text(it, style = small, color = muted, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDeleteForever) { Text("Delete forever", color = JustDoItTheme.brandColors.overdue) }
                    TextButton(onClick = onRestore) { Text("Restore") }
                }
            }
        }
    }
}

/** A deleted list: its name, task count and countdown, with Restore list / Delete forever. */
@Composable
private fun ListGroupCard(
    group: TrashEntry.ListGroup,
    countdown: String,
    isOpen: Boolean,
    onToggleOpen: () -> Unit,
    onRestoreList: () -> Unit,
    onDeleteList: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = group.tasks.size
    val completed = group.tasks.count { it.isCompleted }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // A list: the same icon as in the drawer, on a tile, so it stands apart from the task circles.
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.AutoMirrored.Filled.List, contentDescription = "List", modifier = Modifier.size(22.dp))
                    }
                }
                Column(Modifier.weight(1f)) {
                    Text(group.list.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Deleted list · " + when {
                            count == 0 -> "no tasks"
                            completed == 0 -> countOf(count, "task")
                            else -> "${countOf(count, "task")}, ${number(completed)} completed"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(countdown, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (count > 0) TextButton(onClick = onToggleOpen) { Text(if (isOpen) "Hide tasks" else "Show tasks") }
                TextButton(onClick = onDeleteList) { Text("Delete forever", color = JustDoItTheme.brandColors.overdue) }
                TextButton(onClick = onRestoreList) { Text("Restore list") }
            }
        }
    }
}
