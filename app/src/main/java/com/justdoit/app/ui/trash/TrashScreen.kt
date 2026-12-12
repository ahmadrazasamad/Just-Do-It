package com.justdoit.app.ui.trash

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.trash.TrashTexts
import com.justdoit.app.trash.deleteForeverText
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.ShowMessages
import com.justdoit.app.ui.common.TaskCard
import com.justdoit.app.ui.theme.JustDoItTheme

/** What a "Delete forever" confirmation is about. */
private sealed interface Confirm {
    data class Tasks(val ids: List<Long>, val title: String?, val completed: Int) : Confirm
    data class Group(val group: TrashEntry.ListGroup) : Confirm
    data object Empty : Confirm
}

/**
 * Trash. Tap an item for Restore / Delete forever; long press to select several. A deleted
 * list is a group with "Restore list". Items that expire soonest come first.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(viewModel: TrashViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val selectionMode = selection.isNotEmpty()
    val snackbar = remember { SnackbarHostState() }
    var confirm by remember { mutableStateOf<Confirm?>(null) }

    ShowMessages(viewModel.messages, snackbar, viewModel::undo)
    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Filled.Close, contentDescription = "Stop selecting") } },
                    title = { Text("${selection.size} selected") },
                    actions = {
                        IconButton(onClick = { viewModel.restore(selection.toList()) }) { Icon(AppIcons.RestoreFromTrash, contentDescription = "Restore") }
                        IconButton(onClick = {
                            val chosen = state.tasks.filter { it.id in selection }
                            confirm = Confirm.Tasks(chosen.map { it.id }, null, chosen.count { it.isCompleted })
                        }) { Icon(AppIcons.DeleteForever, contentDescription = "Delete forever") }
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
                    "Items are deleted for good ${TaskRepository.TRASH_KEEP_DAYS} days after they're moved to Trash."
                } else {
                    "Trash is never emptied automatically. You can change this in Settings."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            if (state.loaded && state.isEmpty) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        "Trash is empty",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            } else {
                TrashList(
                    state = state,
                    selection = selection,
                    onToggleSelect = viewModel::toggleSelection,
                    onRestore = { task -> viewModel.restore(listOf(task.id), task.title) },
                    onDeleteForever = { task -> confirm = Confirm.Tasks(listOf(task.id), task.title, if (task.isCompleted) 1 else 0) },
                    onRestoreList = viewModel::restoreList,
                    onDeleteList = { confirm = Confirm.Group(it) },
                )
            }
        }
    }

    confirm?.let { current ->
        val (title, text) = when (current) {
            is Confirm.Tasks -> Pair(
                if (current.title != null) "Delete \"${current.title}\" forever?" else "Delete ${current.ids.size} tasks forever?",
                deleteForeverText(current.ids.size, current.completed),
            )
            is Confirm.Group -> Pair(
                "Delete ${current.group.list.name} forever?",
                deleteForeverText(current.group.tasks.size, current.group.tasks.count { it.isCompleted }, lists = 1),
            )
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
                        is Confirm.Group -> viewModel.deleteListForever(current.group)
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
    // Which deleted lists show their tasks (closed at first: a list can hold hundreds).
    var open by remember { mutableStateOf(emptySet<Long>()) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
        state.entries.forEach { entry ->
            when (entry) {
                is TrashEntry.Single -> item(key = "task-${entry.task.id}") {
                    TrashTaskRow(
                        task = entry.task,
                        countdown = TrashTexts.countdown(entry.trashedAt, state.today, state.zone, state.autoEmpty),
                        selectionMode = selectionMode,
                        selected = entry.task.id in selection,
                        onToggleSelect = { onToggleSelect(entry.task.id) },
                        onRestore = { onRestore(entry.task) },
                        onDeleteForever = { onDeleteForever(entry.task) },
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
                            onToggleOpen = { open = if (isOpen) open - entry.list.id else open + entry.list.id },
                            onRestoreList = { onRestoreList(entry) },
                            onDeleteList = { onDeleteList(entry) },
                            modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (isOpen) {
                        items(entry.tasks, key = { "grouped-${it.id}" }) { task ->
                            TrashTaskRow(
                                task = task,
                                countdown = null,
                                selectionMode = selectionMode,
                                selected = task.id in selection,
                                onToggleSelect = { onToggleSelect(task.id) },
                                onRestore = { onRestore(task) },
                                onDeleteForever = { onDeleteForever(task) },
                                modifier = Modifier.animateItem().padding(start = 40.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A task in Trash. Tap: Restore / Delete forever. */
@Composable
private fun TrashTaskRow(
    task: TaskEntity,
    countdown: String?,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onRestore: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    Box(modifier) {
        TaskCard(
            selectionMode = selectionMode,
            selected = selected,
            onClick = { if (selectionMode) onToggleSelect() else menu = true },
            onClickLabel = "Restore or delete forever",
            onLongClick = onToggleSelect,
            leading = {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            },
        ) {
            Text(task.title, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (task.isCompleted) {
                Text("Completed", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            }
            if (countdown != null) {
                Text(countdown, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Restore") },
                leadingIcon = { Icon(AppIcons.RestoreFromTrash, contentDescription = null) },
                onClick = { menu = false; onRestore() },
            )
            DropdownMenuItem(
                text = { Text("Delete forever", color = JustDoItTheme.brandColors.overdue) },
                leadingIcon = { Icon(AppIcons.DeleteForever, contentDescription = null, tint = JustDoItTheme.brandColors.overdue) },
                onClick = { menu = false; onDeleteForever() },
            )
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
        Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(Modifier.weight(1f)) {
                    Text(group.list.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Deleted list · " + when {
                            count == 0 -> "no tasks"
                            completed == 0 -> if (count == 1) "1 task" else "$count tasks"
                            else -> "$count tasks, $completed completed"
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
