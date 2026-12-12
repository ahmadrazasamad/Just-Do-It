package com.justdoit.app.ui.edit

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.NoteCheck
import com.justdoit.app.data.TaskDraft
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextCheck
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.UserMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** What's in the edit screen's fields. */
data class EditForm(
    val title: String = "",
    val note: String = "",
    val listId: Long = -1,
    val date: LocalDate = LocalDate.now(),
    /** null until a time is picked: it's never filled in automatically. */
    val time: LocalTime? = null,
) {
    val titleCheck: TextCheck get() = TextRules.checkTitle(title)

    /** Why Save is disabled, or null when it can save. */
    val hint: String?
        get() = when {
            titleCheck !is TextCheck.Valid -> "Type a title"
            TextRules.checkNote(note) !is NoteCheck.Valid -> "The note is too long"
            time == null -> "Pick a time"
            listId < 0 -> "Pick a list"
            else -> null
        }
}

/**
 * The edit screen for a new or existing task. The fields live in SavedStateHandle, so typed
 * text survives rotation and Android killing the app in the background.
 */
@HiltViewModel
class EditTaskViewModel @Inject constructor(
    private val repo: TaskRepository,
    private val messages: UserMessages,
    time: TimeSource,
    private val savedState: SavedStateHandle,
) : ViewModel() {

    /** The task being edited; null = a new task. */
    val taskId: Long? = savedState.get<Long>(ARG_TASK_ID)?.takeIf { it >= 0 }

    val lists: StateFlow<List<ListEntity>> =
        repo.observeLists().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _form = MutableStateFlow(savedState.get<EditFormState>(KEY_FORM)?.toForm() ?: EditForm())
    val form: StateFlow<EditForm> = _form.asStateFlow()

    /** The form as first loaded, to ask before discarding changes. */
    private var initial: EditForm = savedState.get<EditFormState>(KEY_INITIAL)?.toForm() ?: _form.value

    private val _loaded = MutableStateFlow(savedState.contains(KEY_FORM))
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** True once saved or deleted: the screen closes. */
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    private var task: TaskEntity? = null

    val hasChanges: Boolean get() = _form.value != initial

    init {
        viewModelScope.launch {
            if (taskId != null) {
                val existing = repo.getTask(taskId)
                if (existing == null || existing.isTrashed) {
                    _closed.value = true
                    return@launch
                }
                task = existing
                if (!_loaded.value) {
                    val form = EditForm(existing.title, existing.note.orEmpty(), existing.listId, existing.dueDate, existing.dueTime)
                    start(form, initialForm = form)
                }
            } else if (!_loaded.value) {
                val listId = savedState.get<Long>(ARG_LIST_ID)?.takeIf { it >= 0 } ?: repo.getDefaultList()?.id ?: -1
                val today = time.today()
                val blank = EditForm(listId = listId, date = today)
                // What was typed in quick add counts as a change, so Back asks before losing it.
                start(
                    form = blank.copy(
                        title = savedState.get<String>(ARG_TITLE).orEmpty(),
                        date = savedState.get<String>(ARG_DATE)?.let(LocalDate::parse) ?: today,
                        time = savedState.get<String>(ARG_TIME)?.let(LocalTime::parse),
                    ),
                    initialForm = blank,
                )
            }
            _loaded.value = true
        }
    }

    private fun start(form: EditForm, initialForm: EditForm) {
        initial = initialForm
        savedState[KEY_INITIAL] = EditFormState.of(initialForm)
        update(form)
    }

    fun update(form: EditForm) {
        _form.value = form
        savedState[KEY_FORM] = EditFormState.of(form)
    }

    fun save() {
        val f = _form.value
        if (f.hint != null) return
        val draft = TaskDraft(
            listId = f.listId,
            title = f.title,
            note = f.note,
            dueDate = f.date,
            dueTime = f.time ?: return,
        )
        viewModelScope.launch {
            try {
                val existing = task
                if (existing == null) {
                    repo.addTask(draft)
                } else {
                    // Repeat settings get their own fields in Phase 5; keep the task's as they are.
                    repo.updateTask(
                        existing.id,
                        draft.copy(
                            repeatType = existing.repeatType,
                            repeatInterval = existing.repeatInterval,
                            repeatWeekdays = existing.repeatWeekdays,
                            repeatIfMissed = existing.repeatIfMissed,
                        ),
                    )
                }
                _closed.value = true
            } catch (e: DataRuleException) {
                messages.post(UserMessage("Couldn't save: ${e.rule.name.lowercase().replace('_', ' ')}"))
            }
        }
    }

    /** Moves the task to Trash; the main screen offers Undo. */
    fun delete() {
        val id = taskId ?: return
        viewModelScope.launch {
            repo.trashTasks(listOf(id))
            messages.post(UserMessage("Moved to Trash") { repo.restoreTasks(listOf(id)) })
            _closed.value = true
        }
    }

    companion object {
        const val ARG_TASK_ID = "taskId"
        const val ARG_LIST_ID = "listId"
        const val ARG_TITLE = "title"
        const val ARG_DATE = "date"
        const val ARG_TIME = "time"
        private const val KEY_FORM = "form"
        private const val KEY_INITIAL = "initialForm"
    }
}

/** [EditForm] in a form SavedStateHandle can store (a Bundle-friendly Serializable). */
data class EditFormState(
    val title: String,
    val note: String,
    val listId: Long,
    val date: String,
    val time: String?,
) : java.io.Serializable {
    fun toForm() = EditForm(title, note, listId, LocalDate.parse(date), time?.let(LocalTime::parse))

    companion object {
        fun of(form: EditForm) = EditFormState(form.title, form.note, form.listId, form.date.toString(), form.time?.toString())
        private const val serialVersionUID = 1L
    }
}
