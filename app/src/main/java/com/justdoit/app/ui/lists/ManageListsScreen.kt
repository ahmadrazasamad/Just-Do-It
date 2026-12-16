package com.justdoit.app.ui.lists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.trash.TrashTexts
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.ShowMessages
import com.justdoit.app.ui.common.countOf
import com.justdoit.app.ui.common.counterText
import com.justdoit.app.ui.common.countsOf
import com.justdoit.app.ui.common.limitInput
import com.justdoit.app.ui.theme.JustDoItTheme

/** Lists: add, rename, reorder (drag the handle), make default, delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageListsScreen(viewModel: ManageListsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pendingDelete by viewModel.pendingDelete.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    var renamingId by rememberSaveable { mutableStateOf<Long?>(null) }

    ShowMessages(viewModel.messages, snackbar, viewModel::undo)

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = { Text("Lists") },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { creating = true },
                // A label and role of its own: without them TalkBack couldn't focus it (QA-011).
                modifier = Modifier.semantics {
                    contentDescription = "New list"
                    role = Role.Button
                },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New list") },
                containerColor = MaterialTheme.colorScheme.primary,
                // White in both themes, like the main screen's "+" (the owner's choice).
                contentColor = Color.White,
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Text(
                "Drag a list by its handle to reorder. The default list (★) gets the tasks you quick-add from All Tasks.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            ReorderableLists(
                lists = state.lists,
                counts = state.activeCounts,
                onReorder = viewModel::reorder,
                onRename = { renamingId = it.id },
                onMakeDefault = viewModel::makeDefault,
                onMove = viewModel::move,
                onDelete = viewModel::askDelete,
            )
        }
    }

    if (creating) {
        NameDialog(
            title = "New list",
            initial = "",
            problem = { viewModel.nameProblem(it, null) },
            onSave = { viewModel.create(it); creating = false },
            onDismiss = { creating = false },
        )
    }
    state.lists.firstOrNull { it.id == renamingId }?.let { list ->
        NameDialog(
            title = "Rename list",
            initial = list.name,
            problem = { viewModel.nameProblem(it, list.id) },
            onSave = { viewModel.rename(list, it); renamingId = null },
            onDismiss = { renamingId = null },
        )
    }
    val trashAutoEmpty by viewModel.trashAutoEmpty.collectAsStateWithLifecycle()
    pendingDelete?.let { pending ->
        AlertDialog(
            onDismissRequest = viewModel::cancelDelete,
            title = { Text("Delete ${pending.list.name}?") },
            text = {
                Text(
                    deleteListText(pending.counts.active, pending.counts.completed) + TrashTexts.afterDays(trashAutoEmpty),
                )
            },
            confirmButton = {
                TextButton(onClick = viewModel::confirmDelete) {
                    Text("Move to Trash", color = JustDoItTheme.brandColors.overdue)
                }
            },
            dismissButton = { TextButton(onClick = viewModel::cancelDelete) { Text("Cancel") } },
        )
    }
}

/**
 * The Delete list confirmation, naming only the counts that aren't 0: "Moves 1 task…" (none
 * completed), "Moves 3 completed tasks…" (none active), "Moves 2 active and 1 completed task…".
 */
internal fun deleteListText(active: Int, completed: Int): String = when {
    active + completed == 0 -> "The empty list moves to Trash. You can restore it from Trash."
    else -> {
        val tasks = if (completed == 0) countOf(active, "task") else countsOf(listOf(active to "active", completed to "completed"), "task")
        "Moves $tasks to Trash, together with the list. You can restore them all from Trash with \"Restore list\"."
    }
}

/**
 * The lists, in a column whose rows can be dragged by their handle. Few lists, so a plain
 * column (not lazy) keeps the drag simple: every row is laid out and has the same height.
 */
@Composable
private fun ReorderableLists(
    lists: List<ListEntity>,
    counts: Map<Long, Int>,
    onReorder: (List<Long>) -> Unit,
    onRename: (ListEntity) -> Unit,
    onMakeDefault: (ListEntity) -> Unit,
    onMove: (ListEntity, Int) -> Unit,
    onDelete: (ListEntity) -> Unit,
) {
    val order = remember { mutableStateListOf<ListEntity>() }
    var draggedId by remember { mutableStateOf<Long?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    var rowHeight by remember { mutableIntStateOf(1) }
    var orderAtStart by remember { mutableStateOf(emptyList<Long>()) }

    // Follow the database, except while a row is being dragged. (After a drop, the dragged
    // order stays on screen until the database reports the saved order: no flicker.)
    LaunchedEffect(lists) {
        if (draggedId == null) {
            order.clear()
            order.addAll(lists)
        }
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
        order.forEachIndexed { index, list ->
            key(list.id) {
                val dragging = draggedId == list.id
                ListRow(
                    list = list,
                    count = counts[list.id] ?: 0,
                    dragging = dragging,
                    isFirst = index == 0,
                    isLast = index == order.lastIndex,
                    handleModifier = Modifier.pointerInput(list.id) {
                        detectHandleDrag(
                            onStart = {
                                orderAtStart = order.map { it.id }
                                draggedId = list.id
                                dragOffset = 0f
                            },
                            onDrag = { dy ->
                                dragOffset += dy
                                val i = order.indexOfFirst { it.id == list.id }
                                if (dragOffset > rowHeight / 2f && i < order.lastIndex) {
                                    order.add(i + 1, order.removeAt(i)); dragOffset -= rowHeight
                                } else if (dragOffset < -rowHeight / 2f && i > 0) {
                                    order.add(i - 1, order.removeAt(i)); dragOffset += rowHeight
                                }
                            },
                            onEnd = {
                                val newOrder = order.map { it.id }
                                if (newOrder != orderAtStart) onReorder(newOrder)
                                draggedId = null; dragOffset = 0f
                            },
                        )
                    },
                    modifier = Modifier
                        .onSizeChanged { rowHeight = it.height.coerceAtLeast(1) }
                        .zIndex(if (dragging) 1f else 0f)
                        .graphicsLayer { translationY = if (dragging) dragOffset else 0f },
                    onRename = { onRename(list) },
                    onMakeDefault = { onMakeDefault(list) },
                    onMoveUp = { onMove(list, -1) },
                    onMoveDown = { onMove(list, 1) },
                    onDelete = { onDelete(list) },
                )
            }
        }
    }
}

/** A vertical drag on the handle, starting at once. */
private suspend fun PointerInputScope.detectHandleDrag(
    onStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onEnd: () -> Unit,
) = detectVerticalDragGestures(
    onDragStart = { onStart() },
    onDragEnd = onEnd,
    onDragCancel = onEnd,
    onVerticalDrag = { change, dy -> change.consume(); onDrag(dy) },
)

@Composable
private fun ListRow(
    list: ListEntity,
    count: Int,
    dragging: Boolean,
    isFirst: Boolean,
    isLast: Boolean,
    handleModifier: Modifier,
    modifier: Modifier,
    onRename: () -> Unit,
    onMakeDefault: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = if (dragging) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        shadowElevation = if (dragging) 4.dp else 0.dp,
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 64.dp)
                    .clickable(onClickLabel = "Rename", onClick = onRename)
                    .semantics {
                        customActions = buildList {
                            if (!isFirst) add(CustomAccessibilityAction("Move up") { onMoveUp(); true })
                            if (!isLast) add(CustomAccessibilityAction("Move down") { onMoveDown(); true })
                        }
                    }
                    .padding(end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(handleModifier.size(56.dp), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.DragHandle, contentDescription = "Drag to reorder", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(list.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (list.isDefault) {
                            Icon(Icons.Filled.Star, contentDescription = "Default list", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        text = if (count == 0) "No active tasks" else countOf(count, "active task"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More for ${list.name}") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; onRename() })
                        if (!list.isDefault) DropdownMenuItem(text = { Text("Make default") }, onClick = { menu = false; onMakeDefault() })
                        if (!isFirst) DropdownMenuItem(text = { Text("Move up") }, onClick = { menu = false; onMoveUp() })
                        if (!isLast) DropdownMenuItem(text = { Text("Move down") }, onClick = { menu = false; onMoveDown() })
                        DropdownMenuItem(
                            text = { Text("Delete", color = if (list.isDefault) MaterialTheme.colorScheme.onSurfaceVariant else JustDoItTheme.brandColors.overdue) },
                            onClick = { menu = false; onDelete() },
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

/** Name a new list or rename one. Save is disabled, with the reason, until the name is fine. */
@Composable
private fun NameDialog(
    title: String,
    initial: String,
    problem: (String) -> String?,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val issue = problem(name)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = limitInput(it.replace('\n', ' '), TextRules.LIST_NAME_MAX) },
                label = { Text("Name") },
                singleLine = true,
                isError = issue != null && name.isNotEmpty(),
                supportingText = {
                    Row(Modifier.fillMaxWidth()) {
                        // Empty: a short hint why Save is off, like "Type a title" in quick add.
                        Text(if (name.isEmpty()) "Type a name" else issue.orEmpty(), modifier = Modifier.weight(1f))
                        Text(counterText(name, TextRules.LIST_NAME_MAX))
                    }
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.focusRequester(focus),
            )
        },
        confirmButton = { TextButton(onClick = { onSave(name) }, enabled = issue == null) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
