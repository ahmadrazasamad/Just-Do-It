package com.justdoit.app.data

import androidx.paging.PagingSource
import androidx.room.withTransaction
import com.justdoit.app.data.db.JustDoItDatabase
import com.justdoit.app.data.db.dao.TaskCounts
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.db.entity.TaskEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** What the user fills in for a task (quick add or the edit screen). */
data class TaskDraft(
    val listId: Long,
    val title: String,
    val note: String? = null,
    val dueDate: LocalDate,
    val dueTime: LocalTime,
    val repeatType: RepeatType = RepeatType.NONE,
    val repeatInterval: Int = 1,
    val repeatWeekdays: Int = 0,
    val repeatIfMissed: IfMissed = IfMissed.SKIP,
)

/** The result of completing a task: the completed occurrence and the next one, if one was created. */
data class Completion(val completed: TaskEntity, val next: TaskEntity?)

/** What a permanent delete removed (or would remove). */
data class PurgeCounts(val tasks: Int, val completedTasks: Int, val lists: Int)

/** When a task's reminder should fire. */
data class ReminderSlot(val taskId: Long, val triggerAtMillis: Long)

/** What the daily summary lists: overdue tasks, then the others due later today. */
data class DailySummary(val overdue: List<TaskEntity>, val dueToday: List<TaskEntity>) {
    val isEmpty: Boolean get() = overdue.isEmpty() && dueToday.isEmpty()
}

/**
 * Every change to lists and tasks goes through here. It applies the rules (text, names, default
 * list, repeats, Trash batches) and sets `updated_at` on user actions only.
 *
 * The only permanent deletes are [deleteTrashedBefore] / [emptyTrash] (Trash only) and removing
 * an untouched next occurrence when its predecessor is un-completed.
 */
@Singleton
class TaskRepository @Inject constructor(
    private val db: JustDoItDatabase,
    private val time: TimeSource,
) {
    private val lists = db.listDao()
    private val tasks = db.taskDao()
    private val stats = db.statsDao()

    // =========================================================================================
    // Reading
    // =========================================================================================

    fun observeLists(): Flow<List<ListEntity>> = lists.observeLists()
    fun observeTrashedLists(): Flow<List<ListEntity>> = lists.observeTrashedLists()
    fun observeActive(listId: Long? = null): Flow<List<TaskEntity>> =
        if (listId == null) tasks.observeActive() else tasks.observeActiveInList(listId)
    fun observeCompleted(listId: Long? = null): Flow<List<TaskEntity>> =
        if (listId == null) tasks.observeCompleted() else tasks.observeCompletedInList(listId)
    fun observeTrash(): Flow<List<TaskEntity>> = tasks.observeTrash()

    /** Active tasks per list id. */
    /**
     * What the widget shows: the first [limit] active tasks and how many active tasks there
     * are in all, read together so thousands of tasks never load just to draw a few rows.
     */
    fun observeWidgetTasks(limit: Int): Flow<Pair<List<TaskEntity>, Int>> =
        combine(tasks.observeActiveFirst(limit), tasks.observeActiveCount()) { first, count -> first to count }

    fun observeActiveCounts(): Flow<Map<Long, Int>> =
        tasks.observeActiveCounts().map { rows -> rows.associate { it.listId to it.count } }
    fun observeChangeCounter(): Flow<Long> = stats.observeChangeCounter()
    fun observeTaskCount(): Flow<Int> = stats.observeTaskCount()

    suspend fun getLists(): List<ListEntity> = lists.getLists()
    suspend fun getDefaultList(): ListEntity? = lists.getDefault()
    suspend fun getTask(id: Long): TaskEntity? = tasks.getById(id)
    fun observeTask(id: Long): Flow<TaskEntity?> = tasks.observeById(id)
    suspend fun changeCounter(): Long = stats.changeCounter()

    /**
     * Search: text, status and list filter in one query. With nothing typed, the filters alone
     * show the whole set.
     */
    suspend fun search(text: String, status: SearchStatus, listId: Long? = null, limit: Int = 500): List<TaskEntity> {
        val match = SearchQuery.toMatch(text)
        if (match != null) return tasks.search(match, status.name, listId, limit)
        return when (status) {
            SearchStatus.ALL -> tasks.browseNotTrashed(listId, limit)
            SearchStatus.ACTIVE -> tasks.browseActive(listId, limit)
            SearchStatus.COMPLETED -> tasks.browseCompleted(listId, limit)
            SearchStatus.TRASH -> tasks.browseTrash(listId, limit)
        }
    }

    /**
     * The Completed screen, a page at a time: newest first, optionally one list and a search
     * (start of words, like Search).
     */
    fun pageCompleted(listId: Long?, text: String): PagingSource<Int, TaskEntity> {
        val match = SearchQuery.toMatch(text)
        return when {
            match != null -> tasks.pageCompletedMatching(match, listId)
            listId == null -> tasks.pageCompleted()
            else -> tasks.pageCompletedInList(listId)
        }
    }

    /**
     * The reminders to schedule (after a reboot, a time or time-zone change, an app update).
     * Only reads: rescheduling never changes a task, so `updated_at` stays as it was.
     */
    suspend fun remindersToSchedule(): List<ReminderSlot> = remindersFrom(activeTasks())

    /** Every active task (one read, shared by the reminders and the daily summary in a sync). */
    suspend fun activeTasks(): List<TaskEntity> = tasks.getActive()

    /** The future reminders among [active] (from [activeTasks]). */
    fun remindersFrom(active: List<TaskEntity>): List<ReminderSlot> {
        val now = time.nowMillis()
        return active.mapNotNull { task ->
            val at = reminderAt(task)
            // Already due: it shows as overdue, no notification.
            if (at > now) ReminderSlot(task.id, at) else null
        }
    }

    /**
     * Active tasks whose reminder falls in [fromMillis]..[toMillis]: the reminders due at the
     * same minute as an alarm that just fired. Reads only tasks due around then (or snoozed).
     */
    suspend fun remindersDueBetween(fromMillis: Long, toMillis: Long): List<TaskEntity> {
        val zone = time.zone()
        val firstDay = java.time.Instant.ofEpochMilli(fromMillis).atZone(zone).toLocalDate().minusDays(1)
        val lastDay = java.time.Instant.ofEpochMilli(toMillis).atZone(zone).toLocalDate().plusDays(1)
        return tasks.getActiveDueOrSnoozedBetween(firstDay, lastDay, fromMillis, toMillis)
            .filter { reminderAt(it) in fromMillis..toMillis }
    }

    /** When a task's due date and time is, in the phone's current time zone. */
    fun dueMillis(task: TaskEntity): Long =
        task.dueDate.atTime(task.dueTime).atZone(time.zone()).toInstant().toEpochMilli()

    /** When a task reminds: at its due time, or when its snooze ends if that's later. */
    fun reminderAt(task: TaskEntity): Long = maxOf(dueMillis(task), task.snoozedUntil ?: Long.MIN_VALUE)

    /**
     * The daily summary's tasks: the overdue ones (oldest first), then the rest of today's
     * (by time). Only active tasks.
     */
    suspend fun dailySummary(): DailySummary = dailySummaryFrom(activeTasks())

    /** The daily summary from [active] (from [activeTasks]). */
    fun dailySummaryFrom(active: List<TaskEntity>): DailySummary {
        val now = time.nowMillis()
        val today = time.today()
        val sorted = active.sortedWith(compareBy({ it.dueDate }, { it.dueTime }))
        val (overdue, notYet) = sorted.partition { dueMillis(it) < now }
        return DailySummary(overdue = overdue, dueToday = notYet.filter { it.dueDate == today })
    }

    // =========================================================================================
    // Lists
    // =========================================================================================

    suspend fun createList(name: String): ListEntity = db.withTransaction {
        val cleaned = checkedListName(name)
        requireNameFree(cleaned, exceptId = null)
        val now = time.nowMillis()
        val list = ListEntity(
            uid = newUid(),
            name = cleaned,
            sortOrder = (lists.maxSortOrder() ?: -1) + 1,
            isDefault = false,
            createdAt = now,
            updatedAt = now,
        )
        list.copy(id = lists.insert(list))
    }

    suspend fun renameList(listId: Long, name: String): ListEntity = db.withTransaction {
        val list = listInUse(listId)
        val cleaned = checkedListName(name)
        requireNameFree(cleaned, exceptId = listId)
        list.copy(name = cleaned, updatedAt = time.nowMillis()).also { lists.update(it) }
    }

    suspend fun setDefaultList(listId: Long) = db.withTransaction {
        val list = listInUse(listId)
        if (list.isDefault) return@withTransaction
        val now = time.nowMillis()
        lists.clearDefault(now)
        lists.update(list.copy(isDefault = true, updatedAt = now))
    }

    /** Saves a new order for the lists in use. */
    suspend fun reorderLists(listIdsInOrder: List<Long>) = db.withTransaction {
        val now = time.nowMillis()
        listIdsInOrder.forEachIndexed { index, id -> lists.setSortOrder(id, index, now) }
    }

    /** Counts for the delete confirmation: "Moves 12 active and 340 completed tasks to Trash". */
    suspend fun countTasksInList(listId: Long): TaskCounts = tasks.countInList(listId)

    /**
     * Moves a list and all its tasks (active and completed) to Trash, as one batch. Tasks that
     * were already in Trash keep their own batch. Returns the batch id.
     */
    suspend fun trashList(listId: Long): String = db.withTransaction {
        val list = listInUse(listId)
        if (list.isDefault) throw DataRuleException(DataRule.DEFAULT_LIST_CANNOT_BE_DELETED)
        val now = time.nowMillis()
        val batch = newUid()
        tasks.trashAllInList(listId, batch, now)
        lists.update(list.copy(trashedAt = now, trashBatch = batch, updatedAt = now))
        batch
    }

    /**
     * "Restore list" in Trash: restores the list(s) and the tasks trashed together in [batch].
     * Tasks trashed individually earlier stay in Trash.
     */
    suspend fun restoreTrashBatch(batch: String) = db.withTransaction {
        val now = time.nowMillis()
        lists.getAll().filter { it.trashBatch == batch }.forEach { restoreListRow(it, now) }
        // A task whose list is still in Trash (from another batch) brings that list back too.
        tasks.getByTrashBatch(batch).forEach { task -> restoreListOfTask(task, now) }
        tasks.restoreBatch(batch, now)
    }

    // =========================================================================================
    // Tasks
    // =========================================================================================

    suspend fun addTask(draft: TaskDraft): TaskEntity = db.withTransaction {
        val checked = checkDraft(draft)
        listInUse(draft.listId)
        val now = time.nowMillis()
        val uid = newUid()
        val task = TaskEntity(
            uid = uid,
            listId = draft.listId,
            title = checked.title,
            note = checked.note,
            dueDate = draft.dueDate,
            dueTime = draft.dueTime.truncatedTo(ChronoUnit.MINUTES),
            repeatType = draft.repeatType,
            repeatInterval = checked.interval,
            repeatWeekdays = checked.weekdays,
            repeatAnchorDate = if (draft.repeatType == RepeatType.NONE) null else draft.dueDate,
            repeatIfMissed = draft.repeatIfMissed,
            seriesUid = if (draft.repeatType == RepeatType.NONE) null else uid,
            createdAt = now,
            updatedAt = now,
            sortOrder = (tasks.maxSortOrder() ?: -1) + 1,
        )
        task.copy(id = tasks.insert(task))
    }

    /** Saves the edit screen: text, date, time, repeat and list. */
    suspend fun updateTask(taskId: Long, draft: TaskDraft): TaskEntity = db.withTransaction {
        val task = taskNotInTrash(taskId)
        val checked = checkDraft(draft)
        if (draft.listId != task.listId) listInUse(draft.listId)
        val repeats = draft.repeatType != RepeatType.NONE
        val scheduleChanged = draft.dueDate != task.dueDate || draft.repeatType != task.repeatType ||
            checked.interval != task.repeatInterval || checked.weekdays != task.repeatWeekdays
        val updated = task.copy(
            listId = draft.listId,
            title = checked.title,
            note = checked.note,
            dueDate = draft.dueDate,
            dueTime = draft.dueTime.truncatedTo(ChronoUnit.MINUTES),
            repeatType = draft.repeatType,
            repeatInterval = checked.interval,
            repeatWeekdays = checked.weekdays,
            // A new date or rule pins the schedule to the new due date.
            repeatAnchorDate = when {
                !repeats -> null
                scheduleChanged || task.repeatAnchorDate == null -> draft.dueDate
                else -> task.repeatAnchorDate
            },
            repeatIfMissed = draft.repeatIfMissed,
            seriesUid = task.seriesUid ?: if (repeats) task.uid else null,
            // A new due time also replaces any snooze.
            snoozedUntil = if (scheduleChanged || draft.dueTime != task.dueTime) null else task.snoozedUntil,
            updatedAt = time.nowMillis(),
        )
        tasks.update(updated)
        updated
    }

    suspend fun moveTask(taskId: Long, listId: Long): TaskEntity = db.withTransaction {
        val task = taskNotInTrash(taskId)
        listInUse(listId)
        task.copy(listId = listId, updatedAt = time.nowMillis()).also { tasks.update(it) }
    }

    /**
     * Moves several tasks to [listId] in one go. Returns each moved task's previous list, so
     * Undo can put them back.
     */
    suspend fun moveTasks(taskIds: List<Long>, listId: Long): Map<Long, Long> = db.withTransaction {
        listInUse(listId)
        val now = time.nowMillis()
        tasksByIds(taskIds).filter { !it.isTrashed && it.listId != listId }.associate { task ->
            tasks.update(task.copy(listId = listId, updatedAt = now))
            task.id to task.listId
        }
    }

    /**
     * "Snooze" on the notification (user action). Like Done, it does nothing to a task that's
     * already completed (and a task in Trash or deleted is refused), so a late tap on an old
     * notification can't change a finished task.
     */
    suspend fun snoozeTask(taskId: Long, untilMillis: Long): TaskEntity = db.withTransaction {
        val task = taskNotInTrash(taskId)
        if (task.isCompleted) return@withTransaction task
        task.copy(snoozedUntil = untilMillis, updatedAt = time.nowMillis()).also { tasks.update(it) }
    }

    /**
     * Completes a task. For a repeating task the completed occurrence stays as its own entry, and
     * the next occurrence is created, but only if the series has no other active occurrence.
     * The next date counts from the latest due date in the series (active or completed, not
     * trashed), so the same date is never created twice.
     */
    suspend fun completeTask(taskId: Long): Completion = db.withTransaction {
        val task = taskNotInTrash(taskId)
        if (task.isCompleted) return@withTransaction Completion(task, null)
        val now = time.nowMillis()
        val seriesUid = if (task.repeats) task.seriesUid ?: task.uid else task.seriesUid
        val completed = task.copy(completedAt = now, snoozedUntil = null, seriesUid = seriesUid, updatedAt = now)
        tasks.update(completed)

        if (!task.repeats || seriesUid == null || tasks.activeInSeries(seriesUid).isNotEmpty()) {
            return@withTransaction Completion(completed, null)
        }
        val rule = RepeatRule(
            type = task.repeatType,
            interval = task.repeatInterval,
            weekdays = task.repeatWeekdays,
            anchor = task.repeatAnchorDate ?: task.dueDate,
            ifMissed = task.repeatIfMissed,
        )
        val latestDue = tasks.latestDueDateInSeries(seriesUid) ?: task.dueDate
        val nextDate = RepeatRules.nextOccurrence(rule, latestDue, time.today())
        val next = TaskEntity(
            uid = newUid(),
            listId = task.listId,
            title = task.title,
            note = task.note,
            dueDate = nextDate,
            dueTime = task.dueTime,
            repeatType = task.repeatType,
            repeatInterval = task.repeatInterval,
            repeatWeekdays = task.repeatWeekdays,
            repeatAnchorDate = rule.anchor,
            repeatIfMissed = task.repeatIfMissed,
            seriesUid = seriesUid,
            createdFromUid = task.uid,
            createdAt = now,
            updatedAt = now,
            sortOrder = (tasks.maxSortOrder() ?: -1) + 1,
        )
        Completion(completed, next.copy(id = tasks.insert(next)))
    }

    /**
     * Un-completes a task (Undo, or restore from Completed). The next occurrence it created is
     * removed only if it's untouched (never changed, not completed, not trashed); otherwise both
     * stay. Returns the removed occurrence's id, if any.
     */
    suspend fun uncompleteTask(taskId: Long): Long? = db.withTransaction {
        val task = taskNotInTrash(taskId)
        if (!task.isCompleted) return@withTransaction null
        tasks.update(task.copy(completedAt = null, updatedAt = time.nowMillis()))
        tasks.createdFrom(task.uid).firstOrNull { tasks.deleteUntouchedOccurrence(it.id) > 0 }?.id
    }

    /** Moves tasks to Trash as one delete action (one batch). Returns the batch id. */
    suspend fun trashTasks(taskIds: List<Long>): String = db.withTransaction {
        val now = time.nowMillis()
        val batch = newUid()
        tasksByIds(taskIds).filter { !it.isTrashed }.forEach {
            tasks.update(it.copy(trashedAt = now, trashBatch = batch, updatedAt = now))
        }
        batch
    }

    /** Restores tasks from Trash. A task whose list is in Trash brings the list back too. */
    suspend fun restoreTasks(taskIds: List<Long>) = db.withTransaction {
        val now = time.nowMillis()
        tasksByIds(taskIds).filter { it.isTrashed }.forEach { task ->
            restoreListOfTask(task, now)
            tasks.update(task.copy(trashedAt = null, trashBatch = null, updatedAt = now))
        }
    }

    // =========================================================================================
    // Permanent deletes: Trash only
    // =========================================================================================

    /** What [deleteTrashedBefore] would remove, for the confirmation ("…including 3 completed tasks"). */
    suspend fun countTrashedBefore(beforeMillis: Long): PurgeCounts = db.withTransaction {
        val counts = tasks.countTrashedBefore(beforeMillis)
        PurgeCounts(counts.total, counts.completed, lists.countDeletableTrashed(beforeMillis))
    }

    /**
     * Permanently deletes Trash items that went to Trash before [beforeMillis]: tasks first,
     * then deleted lists that no task points to any more. Active and completed tasks (not in
     * Trash) are never touched. "Empty Trash now" and the daily automatic emptying both use this.
     */
    suspend fun deleteTrashedBefore(beforeMillis: Long): PurgeCounts = db.withTransaction {
        val counts = tasks.countTrashedBefore(beforeMillis)
        val deletedTasks = tasks.deleteTrashedBefore(beforeMillis)
        val deletedLists = lists.deleteTrashedWithoutTasks(beforeMillis)
        PurgeCounts(deletedTasks, counts.completed, deletedLists)
    }

    /**
     * "Delete forever" on chosen items in Trash. Only tasks that are in Trash are removed; any
     * other id is ignored. A deleted list stays (as an empty group) until Trash is emptied.
     */
    suspend fun deleteTasksForever(taskIds: List<Long>): PurgeCounts = db.withTransaction {
        var deleted = 0
        var completed = 0
        taskIds.distinct().chunked(MAX_IDS_PER_QUERY).forEach { chunk ->
            completed += tasks.countTrashedByIds(chunk).completed
            deleted += tasks.deleteTrashedByIds(chunk)
        }
        PurgeCounts(deleted, completed, 0)
    }

    /**
     * "Delete forever" on a deleted list's group in Trash: the tasks trashed with it, then the
     * list itself, unless a task trashed separately still points to it.
     */
    suspend fun deleteBatchForever(batch: String): PurgeCounts = db.withTransaction {
        val counts = tasks.countTrashedBatch(batch)
        val deletedTasks = tasks.deleteTrashedBatch(batch)
        val deletedLists = lists.deleteTrashedBatchWithoutTasks(batch)
        PurgeCounts(deletedTasks, counts.completed, deletedLists)
    }

    /** "Empty Trash now": everything in Trash. */
    suspend fun emptyTrash(): PurgeCounts = deleteTrashedBefore(Long.MAX_VALUE)

    /** Automatic emptying: items that have been in Trash longer than [TRASH_KEEP_DAYS]. */
    suspend fun deleteExpiredTrash(): PurgeCounts = deleteTrashedBefore(trashExpiryCutoff())

    fun trashExpiryCutoff(): Long = time.nowMillis() - TimeUnit.DAYS.toMillis(TRASH_KEEP_DAYS)

    // =========================================================================================
    // Helpers
    // =========================================================================================

    /**
     * Tasks by id, read [MAX_IDS_PER_QUERY] ids at a time: SQLite on Android 8-10 allows at most
     * 999 values in one `IN (…)`, and a selection can be larger.
     */
    private suspend fun tasksByIds(ids: List<Long>): List<TaskEntity> =
        ids.distinct().chunked(MAX_IDS_PER_QUERY).flatMap { tasks.getByIds(it) }

    private data class CheckedDraft(val title: String, val note: String?, val interval: Int, val weekdays: Int)

    private fun checkDraft(draft: TaskDraft): CheckedDraft {
        val title = when (val check = TextRules.checkTitle(draft.title)) {
            is TextCheck.Valid -> check.text
            is TextCheck.Invalid -> throw DataRuleException(
                if (check.problem == TextProblem.BLANK) DataRule.BLANK_TITLE else DataRule.TITLE_TOO_LONG,
            )
        }
        val note = when (val check = TextRules.checkNote(draft.note)) {
            is NoteCheck.Valid -> check.note
            NoteCheck.TooLong -> throw DataRuleException(DataRule.NOTE_TOO_LONG)
        }
        val repeats = draft.repeatType != RepeatType.NONE
        val interval = if (repeats) draft.repeatInterval else 1
        if (interval !in 1..MAX_REPEAT_INTERVAL) throw DataRuleException(DataRule.BAD_REPEAT_INTERVAL)
        val weekdays = if (draft.repeatType == RepeatType.WEEKLY) draft.repeatWeekdays and Weekdays.ALL else 0
        if (draft.repeatType == RepeatType.WEEKLY && weekdays == 0) throw DataRuleException(DataRule.WEEKLY_NEEDS_DAYS)
        return CheckedDraft(title, note, interval, weekdays)
    }

    private fun checkedListName(name: String): String = when (val check = TextRules.checkListName(name)) {
        is TextCheck.Valid -> check.text
        is TextCheck.Invalid -> throw DataRuleException(
            if (check.problem == TextProblem.BLANK) DataRule.BLANK_LIST_NAME else DataRule.LIST_NAME_TOO_LONG,
        )
    }

    private suspend fun requireNameFree(name: String, exceptId: Long?) {
        if (!isNameFree(name, exceptId)) throw DataRuleException(DataRule.LIST_NAME_TAKEN)
    }

    private suspend fun isNameFree(name: String, exceptId: Long?): Boolean {
        val key = TextRules.nameKey(name)
        return lists.getLists().none { it.id != exceptId && TextRules.nameKey(it.name) == key }
    }

    /** "Work", or "Work (2)", "Work (3)"… if taken; shortened to stay within the name limit. */
    internal suspend fun freeName(name: String, exceptId: Long): String {
        if (isNameFree(name, exceptId)) return name
        var n = 2
        while (true) {
            val suffix = " ($n)"
            val base = TextRules.takeVisible(name, TextRules.LIST_NAME_MAX - suffix.length).trimEnd()
            val candidate = base + suffix
            if (isNameFree(candidate, exceptId)) return candidate
            n++
        }
    }

    internal suspend fun restoreListRow(list: ListEntity, now: Long) {
        if (!list.isTrashed) return
        val name = freeName(list.name, exceptId = list.id)
        lists.update(list.copy(name = name, trashedAt = null, trashBatch = null, updatedAt = now))
    }

    private suspend fun restoreListOfTask(task: TaskEntity, now: Long) {
        val list = lists.getById(task.listId) ?: return
        restoreListRow(list, now)
    }

    private suspend fun listInUse(listId: Long): ListEntity {
        val list = lists.getById(listId) ?: throw DataRuleException(DataRule.LIST_NOT_FOUND)
        if (list.isTrashed) throw DataRuleException(DataRule.LIST_IN_TRASH)
        return list
    }

    private suspend fun taskNotInTrash(taskId: Long): TaskEntity {
        val task = tasks.getById(taskId) ?: throw DataRuleException(DataRule.TASK_NOT_FOUND)
        if (task.isTrashed) throw DataRuleException(DataRule.TASK_IN_TRASH)
        return task
    }

    private fun newUid(): String = UUID.randomUUID().toString()

    companion object {
        /** Items stay in Trash this long before the automatic emptying removes them. */
        const val TRASH_KEEP_DAYS = 30L
        const val MAX_REPEAT_INTERVAL = 999
        /** SQLite allows at most 999 values in one `IN (…)`; stay well below. */
        private const val MAX_IDS_PER_QUERY = 500
    }
}
