package com.justdoit.app.ui.completed

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.insertSeparators
import androidx.paging.map
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.userMessage
import com.justdoit.app.trash.TrashNotice
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.UserMessages
import com.justdoit.app.ui.common.countOf
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject

/** A row of the Completed screen: a day's header, or a completed task. */
sealed interface CompletedItem {
    data class Day(val date: LocalDate) : CompletedItem
    data class Task(val task: TaskEntity) : CompletedItem
}

/**
 * The Completed archive: completed tasks grouped by the day they were done (newest first),
 * one list or all, with search. Paged (Paging 3), so tens of thousands of tasks stay smooth.
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class CompletedViewModel @Inject constructor(
    private val repo: TaskRepository,
    private val time: TimeSource,
    private val trashNotice: TrashNotice,
    private val savedState: SavedStateHandle,
    shared: UserMessages,
) : ViewModel() {

    val lists: StateFlow<List<ListEntity>> = repo.observeLists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** The list filter (saved across process death); [ALL] = all lists. */
    val listId: StateFlow<Long> = savedState.getStateFlow(KEY_LIST, ALL)
    val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")

    val selection: StateFlow<Set<Long>> = savedState.getStateFlow(KEY_SELECTION, LongArray(0))
        .map { it.toSet() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())

    private val _messages = Channel<UserMessage>(Channel.BUFFERED)

    /** This screen's messages, plus those from the edit screen opened from here (e.g. "Completed · Undo"). */
    val messages: Flow<UserMessage> = merge(_messages.receiveAsFlow(), shared.messages)

    val pages: Flow<PagingData<CompletedItem>> =
        combine(listId, query.debounce { if (it.isBlank()) 0 else 250 }) { list, text -> list to text }
            .flatMapLatest { (list, text) ->
                Pager(PagingConfig(pageSize = 60, enablePlaceholders = false)) {
                    repo.pageCompleted(list.takeIf { it != ALL }, text)
                }.flow
            }
            .map { data ->
                data.map { CompletedItem.Task(it) as CompletedItem }
                    .insertSeparators { before, after ->
                        val next = (after as? CompletedItem.Task)?.task ?: return@insertSeparators null
                        val nextDay = doneDate(next)
                        val previousDay = (before as? CompletedItem.Task)?.task?.let(::doneDate)
                        if (previousDay != nextDay) CompletedItem.Day(nextDay) else null
                    }
            }
            .cachedIn(viewModelScope)

    /** When the task was done, in the phone's time zone. */
    fun doneAt(task: TaskEntity): LocalDateTime =
        Instant.ofEpochMilli(task.completedAt ?: 0).atZone(time.zone()).toLocalDateTime()

    fun doneDate(task: TaskEntity): LocalDate = doneAt(task).toLocalDate()

    fun today(): LocalDate = time.today()

    fun selectList(id: Long?) {
        savedState[KEY_LIST] = id ?: ALL
        clearSelection()
    }

    fun setQuery(text: String) {
        savedState[KEY_QUERY] = text
    }

    /** Un-completes a task: it goes back to the main screen (Undo completes it again). */
    fun restore(task: TaskEntity) = launchSafely {
        repo.uncompleteTask(task.id)
        _messages.send(UserMessage("Restored: ${task.title.short()}") { repo.completeTask(task.id) })
    }

    fun toggleSelection(taskId: Long) {
        val current = selection.value
        setSelection(if (taskId in current) current - taskId else current + taskId)
    }

    fun clearSelection() = setSelection(emptySet())

    private fun setSelection(ids: Set<Long>) {
        savedState[KEY_SELECTION] = ids.toLongArray()
    }

    /** Moves the selected tasks to Trash, as one delete action (with Undo). */
    fun deleteSelected() {
        val ids = selection.value.toList()
        if (ids.isEmpty()) return
        clearSelection()
        launchSafely {
            repo.trashTasks(ids)
            val text = if (ids.size == 1) "Moved to Trash" else "Moved ${countOf(ids.size, "task")} to Trash"
            _messages.send(UserMessage(trashNotice.moved(text)) { repo.restoreTasks(ids) })
        }
    }

    fun undo(message: UserMessage) {
        val undo = message.undo ?: return
        launchSafely { undo() }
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

    companion object {
        const val ALL = -1L
        private const val KEY_LIST = "list"
        private const val KEY_QUERY = "query"
        private const val KEY_SELECTION = "selection"
    }
}
