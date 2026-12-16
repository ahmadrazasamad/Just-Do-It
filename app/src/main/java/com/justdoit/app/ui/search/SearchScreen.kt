package com.justdoit.app.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.SearchStatus
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.trash.TrashTexts
import com.justdoit.app.trash.deleteForeverText
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DueFormat
import com.justdoit.app.ui.common.DueGroup
import com.justdoit.app.ui.common.DueGroups
import com.justdoit.app.ui.common.Highlight
import com.justdoit.app.ui.common.RingCheckbox
import com.justdoit.app.ui.common.SearchField
import com.justdoit.app.ui.common.ShowMessages
import com.justdoit.app.ui.common.TaskCard
import com.justdoit.app.ui.common.TaskMeta
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.theme.JustDoItTheme
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDateTime

private val SearchStatus.label: String
    get() = when (this) {
        SearchStatus.ALL -> "All"
        SearchStatus.ACTIVE -> "Active"
        SearchStatus.COMPLETED -> "Completed"
        SearchStatus.TRASH -> "Trash"
    }

/**
 * Search with filters: pick a status and a list first, then type (or the other way round).
 * Matches are highlighted in titles and notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(viewModel: SearchViewModel, onBack: () -> Unit, onOpenTask: (Long) -> Unit) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val status by viewModel.status.collectAsStateWithLifecycle()
    val listId by viewModel.listId.collectAsStateWithLifecycle()
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val results by viewModel.results.collectAsStateWithLifecycle()
    val autoEmpty by viewModel.trashAutoEmpty.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val focus = remember { FocusRequester() }
    // Which task "Delete forever" asks about: its id, title and whether it was completed, so the
    // question survives rotation.
    var confirmDelete by rememberSaveable { mutableStateOf<Triple<Long, String, Boolean>?>(null) }
    val listNames by viewModel.listNames.collectAsStateWithLifecycle()

    ShowMessages(viewModel.messages, snackbar, viewModel::undo)
    // The keyboard comes up when Search opens with nothing typed.
    LaunchedEffect(Unit) { if (query.isEmpty()) runCatching { focus.requestFocus() } }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = { Text("Search", modifier = Modifier.semantics { heading() }) },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SearchField(query, viewModel::setQuery, placeholder = "Search titles and notes", focusRequester = focus)
            Spacer(Modifier.height(8.dp))
            Filters(
                status = status,
                listName = lists.firstOrNull { it.id == listId }?.name,
                lists = lists.map { it.id to it.name },
                onStatus = viewModel::setStatus,
                onList = viewModel::setList,
            )
            val current = results
            when {
                current == null -> Unit
                current.tasks.isEmpty() -> Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Text(
                        if (current.query.isBlank()) emptyText(status) else "No tasks match \"${current.query.trim()}\"",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                else -> Results(
                    results = current,
                    showList = listId == SearchViewModel.ALL,
                    // Lists in Trash too, so a task in Trash still says which list it was in.
                    listNames = listNames,
                    autoEmpty = autoEmpty,
                    viewModel = viewModel,
                    onOpenTask = onOpenTask,
                    onDeleteForever = { confirmDelete = Triple(it.id, it.title, it.isCompleted) },
                )
            }
        }
    }

    confirmDelete?.let { (taskId, title, completed) ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete \"$title\" forever?", maxLines = 3, overflow = TextOverflow.Ellipsis) },
            text = { Text(deleteForeverText(1, if (completed) 1 else 0)) },
            confirmButton = {
                TextButton(onClick = { viewModel.deleteForever(taskId, title); confirmDelete = null }) {
                    Text("Delete forever", color = JustDoItTheme.brandColors.overdue)
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

/** What an empty search with nothing typed says, for each status. */
private fun emptyText(status: SearchStatus): String = when (status) {
    SearchStatus.ALL -> "No tasks here"
    SearchStatus.ACTIVE -> "No active tasks here"
    SearchStatus.COMPLETED -> "No completed tasks here"
    SearchStatus.TRASH -> "No tasks in Trash here"
}

/** Status chips, then the list filter as a chip with a menu. */
@Composable
private fun Filters(
    status: SearchStatus,
    listName: String?,
    lists: List<Pair<Long, String>>,
    onStatus: (SearchStatus) -> Unit,
    onList: (Long?) -> Unit,
) {
    var listMenu by remember { mutableStateOf(false) }
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(SearchStatus.entries) { option ->
            FilterChip(selected = status == option, onClick = { onStatus(option) }, label = { Text(option.label) })
        }
        item {
            Box {
                FilterChip(
                    selected = listName != null,
                    onClick = { listMenu = true },
                    label = { Text(listName ?: "All Tasks", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = { Icon(Icons.Filled.ArrowDropDown, contentDescription = null) },
                )
                DropdownMenu(expanded = listMenu, onDismissRequest = { listMenu = false }) {
                    DropdownMenuItem(text = { Text("All Tasks") }, onClick = { onList(null); listMenu = false })
                    lists.forEach { (id, name) ->
                        DropdownMenuItem(text = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) }, onClick = { onList(id); listMenu = false })
                    }
                }
            }
        }
    }
}

@Composable
private fun Results(
    results: SearchResults,
    showList: Boolean,
    listNames: Map<Long, String>,
    autoEmpty: Boolean,
    viewModel: SearchViewModel,
    onOpenTask: (Long) -> Unit,
    onDeleteForever: (TaskEntity) -> Unit,
) {
    val format = rememberDueFormat()
    val now = remember(results) { viewModel.now() }
    val mark = SpanStyle(
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        background = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
    )
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 32.dp)) {
        items(results.tasks, key = { it.id }) { task ->
            ResultRow(
                task = task,
                query = results.query,
                mark = mark,
                meta = metaText(task, format, now, viewModel, autoEmpty),
                overdue = !task.isCompleted && !task.isTrashed && DueGroups.groupOf(task.dueDate, task.dueTime, now) == DueGroup.OVERDUE,
                listName = if (showList) listNames[task.listId] else null,
                onOpen = { onOpenTask(task.id) },
                onComplete = { viewModel.complete(task) },
                onRestoreCompleted = { viewModel.restoreCompleted(task) },
                onRestoreFromTrash = { viewModel.restoreFromTrash(task) },
                onDeleteForever = { onDeleteForever(task) },
                modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        if (results.limited) {
            item(key = "limited") {
                Text(
                    "Showing the first ${SearchViewModel.LIMIT} results. Type more to narrow them down.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(24.dp),
                )
            }
        }
    }
}

private fun metaText(task: TaskEntity, format: DueFormat, now: LocalDateTime, viewModel: SearchViewModel, autoEmpty: Boolean): String {
    val today = now.toLocalDate()
    return when {
        task.isTrashed -> "In Trash · " + TrashTexts.countdown(task.trashedAt ?: 0, today, viewModel.zone(), autoEmpty).replaceFirstChar { it.lowercase() }
        task.isCompleted -> format.doneText(
            task.dueDate,
            task.dueTime,
            LocalDateTime.ofInstant(Instant.ofEpochMilli(task.completedAt ?: 0), viewModel.zone()),
        )
        else -> "${format.date(task.dueDate, today)}, ${format.time(task.dueTime)}"
    }
}

/**
 * One result. Active: the circle completes it. Completed: the filled circle restores it.
 * In Trash: tap for Restore / Delete forever. Active and completed tasks open on tap.
 */
@Composable
private fun ResultRow(
    task: TaskEntity,
    query: String,
    mark: SpanStyle,
    meta: String,
    overdue: Boolean,
    listName: String?,
    onOpen: () -> Unit,
    onComplete: () -> Unit,
    onRestoreCompleted: () -> Unit,
    onRestoreFromTrash: () -> Unit,
    onDeleteForever: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var ticking by remember(task.id, task.completedAt) { mutableStateOf(false) }
    LaunchedEffect(ticking) {
        if (ticking) {
            delay(320) // let the circle animate first
            if (task.isCompleted) onRestoreCompleted() else onComplete()
        }
    }
    var menu by remember { mutableStateOf(false) }
    val titleRanges = remember(task.title, query) { Highlight.ranges(task.title, query) }
    val note = task.note
    val noteSnippet = remember(note, query) {
        if (note == null) null else Highlight.ranges(note, query).takeIf { it.isNotEmpty() }?.let { Highlight.snippet(note, it) }
    }
    Box(modifier) {
        TaskCard(
            selectionMode = false,
            selected = false,
            onClick = { if (task.isTrashed) menu = true else onOpen() },
            onClickLabel = if (task.isTrashed) "Restore or delete forever" else "Open",
            onLongClick = null,
            leading = {
                when {
                    task.isTrashed -> Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.Delete, contentDescription = "In Trash", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                    }
                    task.isCompleted -> RingCheckbox(
                        checked = !ticking,
                        onCheckedChange = { if (!it) ticking = true },
                        contentDescription = "Restore ${task.title}",
                    )
                    else -> RingCheckbox(
                        checked = ticking,
                        onCheckedChange = { if (it) ticking = true },
                        contentDescription = "Complete ${task.title}",
                    )
                }
            },
        ) {
            Text(
                Highlight.annotate(task.title, titleRanges, mark),
                style = MaterialTheme.typography.bodyLarge,
                // A completed task's title is slate gray, as on the Completed screen.
                color = if (task.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (noteSnippet != null) {
                Text(
                    Highlight.annotate(noteSnippet.first, noteSnippet.second, mark),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            TaskMeta(
                meta,
                listName,
                task.repeats,
                color = if (overdue) JustDoItTheme.brandColors.overdue else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (task.isTrashed) {
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Restore") },
                    leadingIcon = { Icon(AppIcons.Restore, contentDescription = null) },
                    onClick = { menu = false; onRestoreFromTrash() },
                )
                DropdownMenuItem(
                    text = { Text("Delete forever", color = JustDoItTheme.brandColors.overdue) },
                    leadingIcon = { Icon(AppIcons.DeleteForever, contentDescription = null, tint = JustDoItTheme.brandColors.overdue) },
                    onClick = { menu = false; onDeleteForever() },
                )
            }
        }
    }
}
