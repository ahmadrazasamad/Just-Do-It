package com.justdoit.app.ui.search

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.SearchStatus
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.data.userMessage
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.UserMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import javax.inject.Inject

/** What the search shows, and for which search. */
data class SearchResults(
    val query: String,
    val tasks: List<TaskEntity>,
    /** True when there were more than [SearchViewModel.LIMIT] matches (only the first are shown). */
    val limited: Boolean,
)

/**
 * Search: titles and notes (start of words), with Status (All = active + completed / Active /
 * Completed / Trash) and List filters, all in one database query. Results follow changes made
 * while searching (completing, restoring…).
 */
@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repo: TaskRepository,
    private val time: TimeSource,
    settings: SettingsStore,
    private val savedState: SavedStateHandle,
    shared: UserMessages,
) : ViewModel() {

    val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")
    val status: StateFlow<SearchStatus> = savedState.getStateFlow(KEY_STATUS, SearchStatus.ALL.name)
        .map { name -> SearchStatus.entries.firstOrNull { it.name == name } ?: SearchStatus.ALL }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchStatus.ALL)
    val listId: StateFlow<Long> = savedState.getStateFlow(KEY_LIST, ALL)

    val lists: StateFlow<List<ListEntity>> = repo.observeLists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Every list's name by id, in use or in Trash (a task in Trash may belong to a list in Trash). */
    val listNames: StateFlow<Map<Long, String>> = combine(repo.observeLists(), repo.observeTrashedLists()) { live, trashed ->
        (live + trashed).associate { it.id to it.name }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val trashAutoEmpty: StateFlow<Boolean> = settings.trashAutoEmpty.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /** null while the first search runs. */
    val results: StateFlow<SearchResults?> = combine(
        query.debounce { if (it.isBlank()) 0 else 200 },
        status,
        listId,
        repo.observeChangeCounter(),
    ) { text, status, list, _ -> Triple(text, status, list) }
        .mapLatest { (text, status, list) ->
            val found = repo.search(text, status, list.takeIf { it != ALL }, LIMIT + 1)
            SearchResults(text, found.take(LIMIT), found.size > LIMIT)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _messages = Channel<UserMessage>(Channel.BUFFERED)

    /** This screen's messages, plus those from the edit screen opened from here (e.g. "Completed · Undo"). */
    val messages: Flow<UserMessage> = merge(_messages.receiveAsFlow(), shared.messages)

    fun setQuery(text: String) {
        savedState[KEY_QUERY] = text
    }

    fun setStatus(status: SearchStatus) {
        savedState[KEY_STATUS] = status.name
    }

    fun setList(id: Long?) {
        savedState[KEY_LIST] = id ?: ALL
    }

    fun now(): LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(time.nowMillis()), time.zone())
    fun zone(): ZoneId = time.zone()

    fun complete(task: TaskEntity) = launchSafely {
        repo.completeTask(task.id)
        _messages.send(UserMessage("Completed: ${task.title.short()}") { repo.uncompleteTask(task.id) })
    }

    /** Un-completes a completed task. */
    fun restoreCompleted(task: TaskEntity) = launchSafely {
        repo.uncompleteTask(task.id)
        _messages.send(UserMessage("Restored: ${task.title.short()}") { repo.completeTask(task.id) })
    }

    fun restoreFromTrash(task: TaskEntity) = launchSafely {
        repo.restoreTasks(listOf(task.id))
        _messages.send(UserMessage("Restored: ${task.title.short()}"))
    }

    fun deleteForever(taskId: Long, title: String) = launchSafely {
        repo.deleteTasksForever(listOf(taskId))
        _messages.send(UserMessage("Deleted forever: ${title.short()}"))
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
        const val LIMIT = 500
        private const val KEY_QUERY = "query"
        private const val KEY_STATUS = "status"
        private const val KEY_LIST = "list"
    }
}
