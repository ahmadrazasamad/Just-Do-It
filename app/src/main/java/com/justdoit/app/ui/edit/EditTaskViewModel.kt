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
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.userMessage
import com.justdoit.app.reminders.ReminderPrompt
import com.justdoit.app.trash.TrashNotice
import com.justdoit.app.ui.common.RepeatChoice
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.UserMessages
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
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
    val repeat: RepeatChoice = RepeatChoice(),
    /** An existing repeating task's anchor date ("the 31st"), kept while the due date stays. */
    val anchor: LocalDate? = null,
    /** The "Task finished?" checkbox: the task is completed once saved. */
    val finished: Boolean = false,
) {
    /**
     * The date the repeat description refers to ("on the 31st"). The edit screen drops [anchor]
     * when the date or the repeat changes, as the repository then pins the schedule to the new date.
     */
    val repeatDate: LocalDate get() = anchor ?: date

    val titleCheck: TextCheck get() = TextRules.checkTitle(title)

    /** Why Save is disabled, or null when it can save. */
    val hint: String?
        get() = when {
            titleCheck !is TextCheck.Valid -> "Type a title"
            TextRules.checkNote(note) !is NoteCheck.Valid -> "The note is too long"
            time == null -> "Pick a time"
            listId < 0 -> "Pick a list"
            repeat.problem != null -> "Check the repeat settings"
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
    private val reminderPrompt: ReminderPrompt,
    private val trashNotice: TrashNotice,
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

    /** True when the form was restored after Android killed the app (typed text kept). */
    private val restored = savedState.contains(KEY_FORM)

    /**
     * True once the screen can be used. For an existing task that's only after the task has been
     * read again, even when the form was restored after Android killed the app: until then Save
     * would have no task to update and could add a duplicate.
     */
    private val _loaded = MutableStateFlow(restored && taskId == null)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    /** True once saved or deleted: the screen closes. */
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    /**
     * True while a save or delete runs (and after it succeeds, until the screen closes). Taps on
     * Save or Delete meanwhile are ignored, so a quick double tap can't add a task twice.
     */
    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private var task: TaskEntity? = null

    /**
     * Why this task can't be edited: it was deleted, or it's in Trash (e.g. an old notification
     * or widget row was tapped). The screen says so instead of sliding in and straight out.
     */
    private val _gone = MutableStateFlow<String?>(null)
    val gone: StateFlow<String?> = _gone.asStateFlow()

    /** A save or delete the database refused, shown on this screen (the screen stays open). */
    private val _errors = Channel<String>(Channel.BUFFERED)
    val errors: Flow<String> = _errors.receiveAsFlow()

    val hasChanges: Boolean get() = _form.value != initial

    init {
        viewModelScope.launch {
            if (taskId != null) {
                val existing = repo.getTask(taskId)
                if (existing == null || existing.isTrashed) {
                    _gone.value = if (existing == null) "That task was deleted." else "That task is in Trash."
                    return@launch
                }
                task = existing
                viewModelScope.launch { followFinished(existing.id) }
                if (!restored) {
                    val form = EditForm(
                        title = existing.title,
                        note = existing.note.orEmpty(),
                        listId = existing.listId,
                        date = existing.dueDate,
                        time = existing.dueTime,
                        repeat = RepeatChoice(existing.repeatType, existing.repeatInterval, existing.repeatWeekdays, existing.repeatIfMissed),
                        anchor = existing.repeatAnchorDate,
                        finished = existing.isCompleted,
                    )
                    start(form, initialForm = form)
                }
            } else if (!restored) {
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

    /**
     * While the screen is open, "Task finished?" follows the task when it's completed (or made
     * active again) somewhere else, such as Done on its reminder. A box the user changed here
     * is left as they set it, and the other fields are never touched.
     */
    private suspend fun followFinished(id: Long) {
        repo.observeTask(id).collect { latest ->
            val known = task
            if (latest == null || latest.isTrashed || known == null || _closed.value) return@collect
            task = latest
            if (latest.isCompleted == known.isCompleted || _form.value.finished != initial.finished) return@collect
            initial = initial.copy(finished = latest.isCompleted)
            savedState[KEY_INITIAL] = EditFormState.of(initial)
            update(_form.value.copy(finished = latest.isCompleted))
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
        if (_busy.value || !_loaded.value || f.hint != null) return
        // An existing task not read yet: never fall through to adding it as a new one.
        if (taskId != null && task == null) return
        // Nothing changed: close without writing, so the task stays "untouched" (updated_at kept),
        // which matters when un-completing removes an untouched next occurrence.
        if (task != null && !hasChanges) {
            _busy.value = true
            _closed.value = true
            return
        }
        val draft = f.toDraft() ?: return
        _busy.value = true // set before launching: a second tap in the same frame sees it
        viewModelScope.launch {
            try {
                val existing = task
                if (existing == null) {
                    repo.addTask(draft)
                } else {
                    repo.updateTask(existing.id, draft)
                    if (f.finished != existing.isCompleted) finish(existing.id, f.finished, draft.title)
                }
                reminderPrompt.taskSaved()
                _closed.value = true
            } catch (e: DataRuleException) {
                _busy.value = false // let the user fix it and try again
                _errors.send(e.rule.userMessage())
            }
        }
    }

    /**
     * Saving with "Task finished?" changed completes the task (or makes a finished one active
     * again), after the other changes are saved. The screen it goes back to offers Undo, which
     * reverses only the finishing, as the checkbox on a task card does.
     */
    private suspend fun finish(id: Long, finished: Boolean, title: String) {
        val short = title.trim().short()
        if (finished) {
            repo.completeTask(id)
            messages.post(UserMessage("Completed: $short") { repo.uncompleteTask(id) })
        } else {
            repo.uncompleteTask(id)
            messages.post(UserMessage("Restored: $short") { repo.completeTask(id) })
        }
    }

    private fun EditForm.toDraft(): TaskDraft? = TaskDraft(
        listId = listId,
        title = title,
        note = note,
        dueDate = date,
        dueTime = time ?: return null,
        repeatType = repeat.type,
        repeatInterval = repeat.interval,
        repeatWeekdays = repeat.weekdays,
        repeatIfMissed = repeat.ifMissed,
    )

    private fun String.short(): String =
        if (TextRules.visibleLength(this) > 40) TextRules.takeVisible(this, 39).trimEnd() + "…" else this

    /** Moves the task to Trash; the screen it goes back to offers Undo. */
    fun delete() {
        val id = taskId ?: return
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                repo.trashTasks(listOf(id))
            } catch (e: DataRuleException) {
                _busy.value = false
                _errors.send(e.rule.userMessage())
                return@launch
            }
            messages.post(UserMessage(trashNotice.moved("Moved to Trash")) { repo.restoreTasks(listOf(id)) })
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
    val repeatType: String,
    val repeatInterval: Int,
    val repeatWeekdays: Int,
    val repeatIfMissed: String,
    val anchor: String?,
    val finished: Boolean,
) : java.io.Serializable {
    fun toForm() = EditForm(
        title = title,
        note = note,
        listId = listId,
        date = LocalDate.parse(date),
        time = time?.let(LocalTime::parse),
        repeat = RepeatChoice(RepeatType.valueOf(repeatType), repeatInterval, repeatWeekdays, IfMissed.valueOf(repeatIfMissed)),
        anchor = anchor?.let(LocalDate::parse),
        finished = finished,
    )

    companion object {
        fun of(form: EditForm) = EditFormState(
            title = form.title,
            note = form.note,
            listId = form.listId,
            date = form.date.toString(),
            time = form.time?.toString(),
            repeatType = form.repeat.type.name,
            repeatInterval = form.repeat.interval,
            repeatWeekdays = form.repeat.weekdays,
            repeatIfMissed = form.repeat.ifMissed.name,
            anchor = form.anchor?.toString(),
            finished = form.finished,
        )
        private const val serialVersionUID = 3L
    }
}
