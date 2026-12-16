package com.justdoit.app.ui.completed

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.DueFormat
import com.justdoit.app.ui.common.ListFilterChips
import com.justdoit.app.ui.common.RingCheckbox
import com.justdoit.app.ui.common.SearchField
import com.justdoit.app.ui.common.ShowMessages
import com.justdoit.app.ui.common.TaskCard
import com.justdoit.app.ui.common.TaskMeta
import com.justdoit.app.ui.common.number
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.theme.inHeadingFont
import kotlinx.coroutines.delay

/**
 * The Completed archive: grouped by the day each task was done, newest first. Tap the filled
 * circle to restore a task; long press to select several and move them to Trash.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CompletedScreen(viewModel: CompletedViewModel, onBack: () -> Unit, onOpenTask: (Long) -> Unit) {
    val lists by viewModel.lists.collectAsStateWithLifecycle()
    val listId by viewModel.listId.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val items = viewModel.pages.collectAsLazyPagingItems()
    val selectionMode = selection.isNotEmpty()
    val snackbar = remember { SnackbarHostState() }
    val format = rememberDueFormat()
    val names = lists.associate { it.id to it.name }
    val allLists = listId == CompletedViewModel.ALL
    val today = viewModel.today()

    ShowMessages(viewModel.messages, snackbar, viewModel::undo)
    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Filled.Close, contentDescription = "Stop selecting") } },
                    title = { Text("${number(selection.size)} selected") },
                    actions = { IconButton(onClick = viewModel::deleteSelected) { Icon(Icons.Filled.Delete, contentDescription = "Move to Trash") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                )
            } else {
                TopAppBar(
                    navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                    title = { Text("Completed", modifier = Modifier.semantics { heading() }) },
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SearchField(query, viewModel::setQuery, placeholder = "Search completed tasks")
            Spacer(Modifier.height(8.dp))
            ListFilterChips(lists, listId.takeIf { it != CompletedViewModel.ALL }, viewModel::selectList, enabled = !selectionMode)

            val loading = items.loadState.refresh is LoadState.Loading
            if (!loading && items.itemCount == 0) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    if (query.isNotBlank()) {
                        Text(
                            "No completed tasks match \"${query.trim()}\"",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    } else {
                        // Nothing completed yet (in this list): a picture, like Main and Trash.
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            AllDoneIllustration(Modifier.widthIn(max = 260.dp).fillMaxWidth())
                            Spacer(Modifier.height(24.dp))
                            val listName = lists.firstOrNull { it.id == listId }?.name
                            Text(
                                if (listName == null) "No completed tasks yet" else "No completed tasks in $listName",
                                style = MaterialTheme.typography.titleMedium.inHeadingFont(),
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Tasks you finish are kept here for good, with the day you did them.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
                    items(
                        count = items.itemCount,
                        key = items.itemKey { if (it is CompletedItem.Task) it.task.id else "day-${(it as CompletedItem.Day).date}" },
                        contentType = items.itemContentType { if (it is CompletedItem.Task) "task" else "day" },
                    ) { index ->
                        when (val item = items[index]) {
                            is CompletedItem.Day -> Text(
                                format.date(item.date, today),
                                style = MaterialTheme.typography.titleSmall.inHeadingFont(),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)
                                    .semantics { heading() },
                            )
                            is CompletedItem.Task -> CompletedRow(
                                task = item.task,
                                doneText = doneText(format, item.task, viewModel),
                                listName = if (allLists) names[item.task.listId] else null,
                                selectionMode = selectionMode,
                                selected = item.task.id in selection,
                                onOpen = { onOpenTask(item.task.id) },
                                onToggleSelect = { viewModel.toggleSelection(item.task.id) },
                                onRestore = { viewModel.restore(item.task) },
                                modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                            null -> Spacer(Modifier.height(64.dp))
                        }
                    }
                }
            }
        }
    }
}

private fun doneText(format: DueFormat, task: TaskEntity, viewModel: CompletedViewModel): String =
    format.doneText(task.dueDate, task.dueTime, viewModel.doneAt(task))

/** A completed task: the filled circle restores it (after the circle empties). */
@Composable
fun CompletedRow(
    task: TaskEntity,
    doneText: String,
    listName: String?,
    selectionMode: Boolean,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggleSelect: () -> Unit,
    onRestore: () -> Unit,
    modifier: Modifier = Modifier,
    title: @Composable () -> Unit = {
        // Completed titles are slate gray.
        Text(task.title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
    },
) {
    var restoring by remember(task.id) { mutableStateOf(false) }
    LaunchedEffect(restoring) {
        if (restoring) {
            delay(320) // let the circle empty before the row leaves
            onRestore()
        }
    }
    TaskCard(
        selectionMode = selectionMode,
        selected = selected,
        onClick = { if (selectionMode) onToggleSelect() else onOpen() },
        onLongClick = onToggleSelect,
        modifier = modifier,
        leading = {
            RingCheckbox(
                checked = !restoring,
                onCheckedChange = { if (!it) restoring = true },
                contentDescription = "Restore ${task.title}",
            )
        },
    ) {
        title()
        TaskMeta(doneText, listName, task.repeats)
    }
}
