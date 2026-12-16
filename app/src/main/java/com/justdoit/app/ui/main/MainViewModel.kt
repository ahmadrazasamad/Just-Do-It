package com.justdoit.app.ui.main

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.TaskDraft
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.userMessage
import com.justdoit.app.reminders.ReminderPrompt
import com.justdoit.app.trash.TrashNotice
import com.justdoit.app.ui.common.DueGroup
import com.justdoit.app.ui.common.DueGroups
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.UserMessages
import com.justdoit.app.ui.common.countOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import javax.inject.Inject

data class MainUiState(
    val loaded: Boolean = false,
    val lists: List<ListEntity> = emptyList(),
    /** null = "All Tasks". */
    val selectedList: ListEntity? = null,
    val groups: List<Pair<DueGroup, List<TaskEntity>>> = emptyList(),
    val activeCounts: Map<Long, Int> = emptyMap(),
    val today: LocalDate = LocalDate.now(),
) {
    val listNames: Map<Long, String> get() = lists.associate { it.id to it.name }
    val totalActive: Int get() = activeCounts.values.sum()
    val isEmpty: Boolean get() = groups.isEmpty()

    /** Where quick add puts a task: the list shown, or the default list from "All Tasks". */
    val quickAddList: ListEntity? get() = selectedList ?: lists.firstOrNull { it.isDefault }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MainViewModel @Inject constructor(
    private val repo: TaskRepository,
    private val time: TimeSource,
    private val messages: UserMessages,
    private val reminderPrompt: ReminderPrompt,
    private val trashNotice: TrashNotice,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** Selected list id, saved across process death; [ALL] = "All Tasks". */
    private val selectedListId: StateFlow<Long> = savedState.getStateFlow(KEY_LIST, ALL)

    /** Tasks selected with a long press (ids), saved across process death. */
    val selection: StateFlow<Set<Long>> = savedState.getStateFlow(KEY_SELECTION, LongArray(0))
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    val userMessages: Flow<UserMessage> = messages.messages

    /** The current time, once a minute on the minute, so tasks move to Overdue as time passes. */
    private val clock: Flow<LocalDateTime> = flow {
        while (true) {
            val now = time.nowMillis()
            emit(LocalDateTime.ofInstant(Instant.ofEpochMilli(now), time.zone()))
            delay(60_000 - now % 60_000 + 50)
        }
    }

    val state: StateFlow<MainUiState> = combine(
        repo.observeLists(),
        selectedListId,
        selectedListId.flatMapLatest { id -> repo.observeActive(id.takeIf { it != ALL }) },
        repo.observeActiveCounts(),
        clock,
    ) { lists, selectedId, tasks, counts, now ->
        val selected = lists.firstOrNull { it.id == selectedId }
        if (selectedId != ALL && selected == null) selectList(null) // the list was deleted
        MainUiState(
            loaded = true,
            lists = lists,
            selectedList = selected,
            groups = DueGroups.group(tasks, now),
            activeCounts = counts,
            today = now.toLocalDate(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    fun selectList(listId: Long?) {
        savedState[KEY_LIST] = listId ?: ALL
        clearSelection()
    }

    // ---- Completing ------------------------------------------------------------------------

    fun complete(task: TaskEntity) = launchSafely {
        repo.completeTask(task.id)
        messages.post(UserMessage("Completed: ${task.title.short()}") { repo.uncompleteTask(task.id) })
    }

    // ---- Selection --------------------------------------------------------------------------

    fun toggleSelection(taskId: Long) {
        val current = selection.value
        setSelection(if (taskId in current) current - taskId else current + taskId)
    }

    fun clearSelection() = setSelection(emptySet())

    private fun setSelection(ids: Set<Long>) {
        savedState[KEY_SELECTION] = ids.toLongArray()
    }

    /** Moves the selected tasks to Trash, as one delete action. */
    fun deleteSelected() {
        val ids = selection.value.toList()
        if (ids.isEmpty()) return
        clearSelection()
        launchSafely {
            repo.trashTasks(ids)
            val text = if (ids.size == 1) "Moved to Trash" else "Moved ${countOf(ids.size, "task")} to Trash"
            messages.post(UserMessage(trashNotice.moved(text)) { repo.restoreTasks(ids) })
        }
    }

    fun moveSelected(target: ListEntity) {
        val ids = selection.value.toList()
        if (ids.isEmpty()) return
        clearSelection()
        launchSafely {
            val previous = repo.moveTasks(ids, target.id)
            if (previous.isEmpty()) return@launchSafely
            val text = if (previous.size == 1) "Moved to ${target.name}" else "Moved ${countOf(previous.size, "task")} to ${target.name}"
            messages.post(
                UserMessage(text) {
                    previous.entries.groupBy({ it.value }, { it.key }).forEach { (listId, taskIds) ->
                        runCatching { repo.moveTasks(taskIds, listId) }
                    }
                },
            )
        }
    }

    // ---- Quick add --------------------------------------------------------------------------

    fun quickAdd(title: String, listId: Long, date: LocalDate, dueTime: LocalTime) = launchSafely {
        repo.addTask(TaskDraft(listId = listId, title = title, dueDate = date, dueTime = dueTime))
        reminderPrompt.taskSaved()
    }

    // ---- Snackbar ---------------------------------------------------------------------------

    fun undo(message: UserMessage) {
        val undo = message.undo ?: return
        launchSafely { undo() }
    }

    private fun launchSafely(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: DataRuleException) {
                messages.post(UserMessage(e.rule.userMessage()))
            }
        }
    }

    private fun String.short(): String =
        if (TextRules.visibleLength(this) > 40) TextRules.takeVisible(this, 39).trimEnd() + "…" else this

    companion object {
        const val ALL = -1L
        private const val KEY_LIST = "selectedList"
        private const val KEY_SELECTION = "selection"
    }
}
