package com.justdoit.app.ui.trash

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.PurgeCounts
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.data.userMessage
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.countOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject

/** An entry in Trash: a deleted list with the tasks trashed together with it, or one task. */
sealed interface TrashEntry {
    val trashedAt: Long

    data class ListGroup(val list: ListEntity, val tasks: List<TaskEntity>) : TrashEntry {
        override val trashedAt: Long get() = list.trashedAt ?: 0
        val batch: String get() = list.trashBatch.orEmpty()
    }

    data class Single(val task: TaskEntity) : TrashEntry {
        override val trashedAt: Long get() = task.trashedAt ?: 0
    }
}

data class TrashUiState(
    val loaded: Boolean = false,
    /** Sorted so the items that expire soonest come first. */
    val entries: List<TrashEntry> = emptyList(),
    val trashedLists: Int = 0,
    val autoEmpty: Boolean = true,
    /** Every list's name by id (in use or in Trash), to say which list a task was in. */
    val listNames: Map<Long, String> = emptyMap(),
    val today: LocalDate = LocalDate.now(),
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    val tasks: List<TaskEntity> get() = entries.flatMap { if (it is TrashEntry.ListGroup) it.tasks else listOf((it as TrashEntry.Single).task) }
    val isEmpty: Boolean get() = entries.isEmpty()

    /**
     * How many tasks deleted on their own (not with the list) still belong to [group]'s list:
     * while there are any, "Delete forever" on the group deletes its tasks but keeps the list.
     */
    fun tasksKeepingList(group: TrashEntry.ListGroup): Int =
        entries.count { it is TrashEntry.Single && it.task.listId == group.list.id }
}

/**
 * Trash: restore, delete forever, or empty it. A deleted list shows as a group with the tasks
 * that went to Trash with it; tasks deleted on their own are separate items.
 */
@HiltViewModel
class TrashViewModel @Inject constructor(
    private val repo: TaskRepository,
    private val time: TimeSource,
    settings: SettingsStore,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** The date, rechecked every hour, so the countdowns move on at midnight. */
    private val today: Flow<LocalDate> = flow {
        while (true) {
            emit(time.today())
            delay(60 * 60 * 1000L)
        }
    }

    val state: StateFlow<TrashUiState> = combine(
        repo.observeTrash(),
        repo.observeTrashedLists(),
        repo.observeLists(),
        settings.trashAutoEmpty,
        today,
    ) { tasks, lists, liveLists, autoEmpty, today ->
        val groups = lists.filter { it.trashBatch != null }.associateBy { it.trashBatch }
        val (grouped, singles) = tasks.partition { it.trashBatch in groups.keys }
        val tasksByBatch = grouped.groupBy { it.trashBatch }
        val entries = groups.values.map { TrashEntry.ListGroup(it, tasksByBatch[it.trashBatch].orEmpty()) } +
            singles.map { TrashEntry.Single(it) }
        TrashUiState(
            loaded = true,
            entries = entries.sortedBy { it.trashedAt },
            trashedLists = lists.size,
            autoEmpty = autoEmpty,
            listNames = (liveLists + lists).associate { it.id to it.name },
            today = today,
            zone = time.zone(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrashUiState())

    val selection: StateFlow<Set<Long>> = savedState.getStateFlow(KEY_SELECTION, LongArray(0))
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _messages = Channel<UserMessage>(Channel.BUFFERED)
    val messages: Flow<UserMessage> = _messages.receiveAsFlow()

    fun toggleSelection(taskId: Long) {
        val current = selection.value
        setSelection(if (taskId in current) current - taskId else current + taskId)
    }

    fun clearSelection() = setSelection(emptySet())

    private fun setSelection(ids: Set<Long>) {
        savedState[KEY_SELECTION] = ids.toLongArray()
    }

    /** Restores tasks; a task whose list is in Trash brings the list back too. */
    fun restore(ids: List<Long>, title: String? = null) = launchSafely {
        clearSelection()
        repo.restoreTasks(ids)
        val text = when {
            title != null -> "Restored: ${title.short()}"
            else -> "Restored ${countOf(ids.size, "task")}"
        }
        // No Undo: deleting again would restart the 30-day count, and the list may be back too.
        _messages.send(UserMessage(text))
    }

    /** "Restore list": the list and the tasks deleted together with it. */
    fun restoreList(group: TrashEntry.ListGroup) = launchSafely {
        repo.restoreTrashBatch(group.batch)
        _messages.send(UserMessage("Restored ${group.list.name.short()}"))
    }

    fun deleteForever(ids: List<Long>) = launchSafely {
        clearSelection()
        val counts = repo.deleteTasksForever(ids)
        _messages.send(UserMessage(deletedText(counts)))
    }

    fun deleteListForever(group: TrashEntry.ListGroup) = launchSafely {
        val counts = repo.deleteBatchForever(group.batch)
        val text = when {
            counts.lists == 0 -> "${deletedText(counts)} · ${group.list.name} stays in Trash with its other deleted tasks"
            counts.tasks == 0 -> "Deleted ${group.list.name} forever"
            else -> "Deleted ${group.list.name} and ${countOf(counts.tasks, "task")} forever"
        }
        _messages.send(UserMessage(text))
    }

    fun emptyTrash() = launchSafely {
        clearSelection()
        val counts = repo.emptyTrash()
        _messages.send(UserMessage(if (counts.tasks == 0 && counts.lists == 0) "Trash is empty" else "Trash emptied: ${deletedText(counts).lowercase()}"))
    }

    private fun deletedText(counts: PurgeCounts): String = when {
        counts.tasks == 0 && counts.lists > 0 -> "Deleted ${countOf(counts.lists, "list")} forever"
        counts.lists > 0 -> "Deleted ${countOf(counts.tasks, "task")} and ${countOf(counts.lists, "list")} forever"
        else -> "Deleted ${countOf(counts.tasks, "task")} forever"
    }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: DataRuleException) {
                _messages.send(UserMessage(e.rule.userMessage()))
            }
        }
    }

    private fun String.short(): String =
        if (TextRules.visibleLength(this) > 40) TextRules.takeVisible(this, 39).trimEnd() + "…" else this

    private companion object {
        const val KEY_SELECTION = "selection"
    }
}
