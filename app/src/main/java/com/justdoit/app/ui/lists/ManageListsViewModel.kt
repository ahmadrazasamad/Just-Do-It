package com.justdoit.app.ui.lists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.DataRule
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextCheck
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.db.dao.TaskCounts
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.trash.TrashNotice
import com.justdoit.app.ui.common.UserMessage
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ListsUiState(
    val lists: List<ListEntity> = emptyList(),
    val activeCounts: Map<Long, Int> = emptyMap(),
)

/** A list about to be deleted, with what moves to Trash with it. */
data class PendingDelete(val list: ListEntity, val counts: TaskCounts)

@HiltViewModel
class ManageListsViewModel @Inject constructor(
    private val repo: TaskRepository,
    private val trashNotice: TrashNotice,
) : ViewModel() {

    /** Whether Trash empties itself after 30 days (for the delete confirmation). */
    val trashAutoEmpty: StateFlow<Boolean> = trashNotice.autoEmpty.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val state: StateFlow<ListsUiState> = combine(repo.observeLists(), repo.observeActiveCounts(), ::ListsUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListsUiState())

    private val _pendingDelete = MutableStateFlow<PendingDelete?>(null)
    val pendingDelete: StateFlow<PendingDelete?> = _pendingDelete.asStateFlow()

    private val _messages = Channel<UserMessage>(Channel.BUFFERED)
    val messages: Flow<UserMessage> = _messages.receiveAsFlow()

    /**
     * The problem with [name] for a list (new when [listId] is null), or null if it's fine.
     * Same rules as the repository: not blank, up to 50 characters, unique ignoring capitals.
     */
    fun nameProblem(name: String, listId: Long?): String? = when (val check = TextRules.checkListName(name)) {
        is TextCheck.Invalid -> if (check.problem.name == "BLANK") "Type a name" else "Up to ${TextRules.LIST_NAME_MAX} characters"
        is TextCheck.Valid -> {
            val key = TextRules.nameKey(check.text)
            val clash = state.value.lists.firstOrNull { it.id != listId && TextRules.nameKey(it.name) == key }
            if (clash != null) "There's already a list called ${clash.name}" else null
        }
    }

    fun create(name: String) = launchSafely { repo.createList(name) }

    fun rename(list: ListEntity, name: String) = launchSafely { repo.renameList(list.id, name) }

    fun makeDefault(list: ListEntity) = launchSafely {
        repo.setDefaultList(list.id)
        _messages.send(UserMessage("${list.name} is now the default list"))
    }

    /** Saves the new order after a drag (or Move up / Move down). */
    fun reorder(idsInOrder: List<Long>) = launchSafely { repo.reorderLists(idsInOrder) }

    fun move(list: ListEntity, by: Int) {
        val ids = state.value.lists.map { it.id }.toMutableList()
        val from = ids.indexOf(list.id)
        val to = (from + by).coerceIn(0, ids.lastIndex)
        if (from < 0 || from == to) return
        ids.add(to, ids.removeAt(from))
        reorder(ids)
    }

    /** Step 1 of deleting: count what goes to Trash, for the confirmation. */
    fun askDelete(list: ListEntity) {
        if (list.isDefault) {
            viewModelScope.launch {
                _messages.send(UserMessage("${list.name} is the default list. Make another list the default first."))
            }
            return
        }
        viewModelScope.launch { _pendingDelete.value = PendingDelete(list, repo.countTasksInList(list.id)) }
    }

    fun cancelDelete() {
        _pendingDelete.value = null
    }

    /** Step 2: the list and all its tasks go to Trash as one batch (Undo restores them). */
    fun confirmDelete() {
        val pending = _pendingDelete.value ?: return
        _pendingDelete.value = null
        launchSafely {
            val batch = repo.trashList(pending.list.id)
            _messages.send(UserMessage(trashNotice.moved("${pending.list.name} moved to Trash")) { repo.restoreTrashBatch(batch) })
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
                _messages.send(UserMessage(explain(e.rule)))
            }
        }
    }

    private fun explain(rule: DataRule): String = when (rule) {
        DataRule.LIST_NAME_TAKEN -> "There's already a list with that name"
        DataRule.DEFAULT_LIST_CANNOT_BE_DELETED -> "Make another list the default first"
        DataRule.BLANK_LIST_NAME -> "Type a name"
        DataRule.LIST_NAME_TOO_LONG -> "Up to ${TextRules.LIST_NAME_MAX} characters"
        else -> "Couldn't save: ${rule.name.lowercase().replace('_', ' ')}"
    }
}
