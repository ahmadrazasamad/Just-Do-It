package com.justdoit.app.ui.main

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.DueGroup
import com.justdoit.app.ui.common.BackupFolderBanner
import com.justdoit.app.ui.common.RemindersOffBanner
import com.justdoit.app.ui.common.ShowMessages
import com.justdoit.app.ui.common.rememberDueFormat
import com.justdoit.app.ui.theme.JustDoItTheme
import kotlinx.coroutines.launch

/**
 * The main screen: active tasks grouped Overdue / Today / Tomorrow / Upcoming, for "All Tasks"
 * or one list (chips under the top bar, or the drawer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onOpenTask: (Long) -> Unit,
    onExpandQuickAdd: (QuickAddDraft) -> Unit,
    onManageLists: () -> Unit,
    onSettings: () -> Unit,
    onCompleted: () -> Unit,
    onTrash: () -> Unit,
    onSearch: () -> Unit,
    openQuickAdd: Boolean = false,
    onQuickAddOpened: () -> Unit = {},
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val selection by viewModel.selection.collectAsStateWithLifecycle()
    val selectionMode = selection.isNotEmpty()
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    // The widget's "+" opens the quick-add sheet as soon as the screen is ready.
    LaunchedEffect(openQuickAdd) {
        if (openQuickAdd) {
            quickAdd = true
            onQuickAddOpened()
        }
    }
    var moveDialog by rememberSaveable { mutableStateOf(false) }

    ShowMessages(viewModel.userMessages, snackbar, viewModel::undo)

    // Back: leave selection, close the drawer, go back to "All Tasks", then leave the app.
    BackHandler(enabled = selectionMode) { viewModel.clearSelection() }
    BackHandler(enabled = !selectionMode && drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !selectionMode && !drawer.isOpen && state.selectedList != null) { viewModel.selectList(null) }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !selectionMode,
        drawerContent = {
            AppDrawer(
                state = state,
                onSelectList = { viewModel.selectList(it); scope.launch { drawer.close() } },
                onManageLists = { scope.launch { drawer.close() }; onManageLists() },
                onCompleted = { scope.launch { drawer.close() }; onCompleted() },
                onTrash = { scope.launch { drawer.close() }; onTrash() },
                onSettings = { scope.launch { drawer.close() }; onSettings() },
            )
        },
    ) {
        Scaffold(
            topBar = {
                if (selectionMode) {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = viewModel::clearSelection) { Icon(Icons.Filled.Close, contentDescription = "Stop selecting") }
                        },
                        title = { Text("${selection.size} selected") },
                        actions = {
                            IconButton(onClick = { moveDialog = true }) { Icon(AppIcons.DriveFileMove, contentDescription = "Move to list") }
                            IconButton(onClick = viewModel::deleteSelected) { Icon(Icons.Filled.Delete, contentDescription = "Move to Trash") }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    )
                } else {
                    TopAppBar(
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Filled.Menu, contentDescription = "Open menu") }
                        },
                        title = {
                            Text(
                                state.selectedList?.name ?: "All Tasks",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.semantics { heading() },
                            )
                        },
                        actions = {
                            IconButton(onClick = onSearch) { Icon(Icons.Filled.Search, contentDescription = "Search") }
                        },
                    )
                }
            },
            floatingActionButton = {
                if (!selectionMode && state.quickAddList != null) {
                    FloatingActionButton(
                        onClick = { quickAdd = true },
                        containerColor = MaterialTheme.colorScheme.primary,
                        // A white plus in both themes (user's choice): a big icon only needs 3:1
                        // contrast, and white on the dark theme's blue is 3.1:1.
                        contentColor = Color.White,
                    ) { Icon(Icons.Filled.Add, contentDescription = "Add task") }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding)) {
                ListChips(state, enabled = !selectionMode, onSelect = viewModel::selectList)
                RemindersOffBanner()
                BackupFolderBanner(onFix = onSettings)
                if (state.loaded && state.isEmpty) {
                    EmptyState(state.selectedList)
                } else {
                    TaskList(state, selection, viewModel, onOpenTask)
                }
            }
        }
    }

    if (quickAdd) {
        val target = state.quickAddList
        if (target != null) {
            QuickAddSheet(
                lists = state.lists,
                initialList = target,
                today = state.today,
                onSave = { title, listId, date, time ->
                    viewModel.quickAdd(title, listId, date, time)
                    quickAdd = false
                },
                onExpand = { draft ->
                    quickAdd = false
                    onExpandQuickAdd(draft)
                },
                onDismiss = { quickAdd = false },
            )
        }
    }

    if (moveDialog) {
        MoveDialog(
            lists = state.lists,
            onMove = { viewModel.moveSelected(it); moveDialog = false },
            onDismiss = { moveDialog = false },
        )
    }
}

/** "All Tasks" and every list, as one row of chips. */
@Composable
private fun ListChips(state: MainUiState, enabled: Boolean, onSelect: (Long?) -> Unit) {
    val rowState = rememberLazyListState()
    val selectedIndex = state.selectedList?.let { selected -> state.lists.indexOfFirst { it.id == selected.id } + 1 } ?: 0
    LaunchedEffect(selectedIndex, state.lists.size) {
        if (state.lists.isNotEmpty()) rowState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        item(key = "all") {
            FilterChip(selected = state.selectedList == null, onClick = { onSelect(null) }, label = { Text("All Tasks") }, enabled = enabled)
        }
        items(state.lists, key = { it.id }) { list ->
            FilterChip(
                selected = state.selectedList?.id == list.id,
                onClick = { onSelect(list.id) },
                label = { Text(list.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun TaskList(
    state: MainUiState,
    selection: Set<Long>,
    viewModel: MainViewModel,
    onOpenTask: (Long) -> Unit,
) {
    val format = rememberDueFormat()
    val names = state.listNames
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        state.groups.forEach { (group, tasks) ->
            item(key = "header-${group.name}", contentType = "header") {
                Text(
                    text = "${group.title}  ${"%,d".format(tasks.size)}",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (group == DueGroup.OVERDUE) JustDoItTheme.brandColors.overdue else MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .animateItem()
                        .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp)
                        .semantics { heading() },
                )
            }
            items(tasks, key = { it.id }, contentType = { "task" }) { task ->
                TaskRow(
                    task = task,
                    dueText = format.dueText(group, task.dueDate, task.dueTime, state.today),
                    overdue = group == DueGroup.OVERDUE,
                    listName = if (state.selectedList == null) names[task.listId] else null,
                    selectionMode = selection.isNotEmpty(),
                    selected = task.id in selection,
                    onOpen = { onOpenTask(task.id) },
                    onToggleSelect = { viewModel.toggleSelection(task.id) },
                    onComplete = { viewModel.complete(task) },
                    modifier = Modifier.animateItem().padding(horizontal = 16.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyState(list: ListEntity?) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            FreeTimeIllustration(Modifier.widthIn(max = 260.dp).fillMaxWidth())
            Spacer(Modifier.height(24.dp))
            Text(
                if (list == null) "Nothing to do" else "Nothing to do in ${list.name}",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Enjoy your free time, or tap + to add a task.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MoveDialog(lists: List<ListEntity>, onMove: (ListEntity) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move to list") },
        text = {
            LazyColumn {
                items(lists, key = { it.id }) { list ->
                    TextButton(onClick = { onMove(list) }, modifier = Modifier.fillMaxWidth()) {
                        Text(list.name, modifier = Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
