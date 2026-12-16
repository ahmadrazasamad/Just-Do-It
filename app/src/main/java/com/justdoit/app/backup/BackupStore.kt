package com.justdoit.app.backup

import androidx.room.withTransaction
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.JustDoItDatabase
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Everything in the database at one moment, for a backup. */
data class Snapshot(val lists: List<ListEntity>, val tasks: List<TaskEntity>, val changeCounter: Long)

/** What an import did. */
data class ImportResult(
    val listsAdded: Int = 0,
    val listsCombined: Int = 0,
    val listsUpdated: Int = 0,
    val tasksAdded: Int = 0,
    val tasksUpdated: Int = 0,
    /** Items the phone already had in the same or a newer version. */
    val unchanged: Int = 0,
)

/**
 * Reads the database for backups and writes imports into it. Each import runs in **one
 * transaction**: if anything fails half-way, the database is left exactly as it was.
 */
@Singleton
class BackupStore @Inject constructor(
    private val db: JustDoItDatabase,
    private val repo: TaskRepository,
    private val time: TimeSource,
) {
    private val lists = db.listDao()
    private val tasks = db.taskDao()
    private val stats = db.statsDao()

    /** Lists and tasks (Trash included) read together, so they always match. */
    suspend fun snapshot(): Snapshot = db.withTransaction {
        Snapshot(lists.getAll(), tasks.getAll(), stats.changeCounter())
    }

    suspend fun changeCounter(): Long = stats.changeCounter()

    /** Writes a full JSON backup; returns the change counter it reflects. */
    suspend fun writeJson(out: OutputStream): Long {
        val snapshot = snapshot()
        BackupFormat.write(out, snapshot.lists, snapshot.tasks, time.nowMillis(), snapshot.changeCounter)
        return snapshot.changeCounter
    }

    suspend fun writeCsv(out: OutputStream) {
        val snapshot = snapshot()
        BackupCsv.write(out, snapshot.lists, snapshot.tasks, time.zone())
    }

    /**
     * **Replace:** the phone's lists and tasks become exactly the backup's. Call it only after
     * the safety backup of the current data has been written.
     */
    suspend fun replaceWith(data: BackupData): ImportResult = db.withTransaction {
        tasks.deleteAllForReplace()
        lists.clearDefaultForReplace()
        lists.deleteAllForReplace()
        val idOf = HashMap<String, Long>()
        for (list in data.lists) idOf[list.uid] = lists.insert(list.toEntity(sortOrder = list.sortOrder, name = list.name))
        tasks.insertAll(data.tasks.map { it.toEntity(idOf.getValue(it.listUid)) })
        ImportResult(listsAdded = data.lists.size, tasksAdded = data.tasks.size)
    }

    /**
     * **Merge:** adds the backup to the phone's data. Lists and tasks are recognised by their
     * UUID; when both sides have one, the more recently changed version wins (on a tie the phone
     * keeps its own). A backup list with a new UUID but the name of a list in use on the phone
     * (ignoring capitals) is combined with it. Nothing on the phone is ever removed, and the
     * phone's default list stays the default.
     */
    suspend fun merge(data: BackupData): ImportResult = db.withTransaction {
        var result = ImportResult()
        val now = time.nowMillis()
        val idOf = HashMap<String, Long>()

        // 1. Lists the phone already has (same UUID).
        val localByUid = lists.getAll().associateBy { it.uid }
        val unmatched = ArrayList<BackupList>()
        for (backup in data.lists) {
            val local = localByUid[backup.uid]
            if (local == null) {
                unmatched += backup
                continue
            }
            idOf[backup.uid] = local.id
            if (backup.updatedAt > local.updatedAt) {
                // The default list can't be in Trash: it keeps its place on the phone.
                val trashed = backup.trashedAt.takeUnless { local.isDefault }
                val name = if (trashed == null) repo.freeName(backup.name, exceptId = local.id) else backup.name
                lists.update(
                    local.copy(
                        name = name,
                        sortOrder = backup.sortOrder,
                        trashedAt = trashed,
                        trashBatch = backup.trashBatch.takeUnless { local.isDefault },
                        updatedAt = backup.updatedAt,
                    ),
                )
                result = result.copy(listsUpdated = result.listsUpdated + 1)
            } else {
                result = result.copy(unchanged = result.unchanged + 1)
            }
        }

        // 2. A list in use with the same name (e.g. the starting lists after a reinstall): combine.
        // It's reported as combined only if the merge adds or changes a task in it (step 4), so
        // merging the same file again says the phone already had everything.
        val combined = HashSet<String>()
        val new = ArrayList<BackupList>()
        for (backup in unmatched) {
            val sameName = if (backup.trashedAt == null) {
                val key = TextRules.nameKey(backup.name)
                lists.getLists().firstOrNull { TextRules.nameKey(it.name) == key }
            } else {
                null
            }
            if (sameName != null) {
                idOf[backup.uid] = sameName.id
                combined += backup.uid
            } else {
                new += backup
            }
        }

        // 3. New lists, after the phone's lists, in the backup's order.
        var order = (lists.maxSortOrder() ?: -1) + 1
        for (backup in new.sortedBy { it.sortOrder }) {
            val name = if (backup.trashedAt == null) repo.freeName(backup.name, exceptId = NO_ID) else backup.name
            idOf[backup.uid] = lists.insert(backup.toEntity(sortOrder = order++, name = name).copy(isDefault = false))
            result = result.copy(listsAdded = result.listsAdded + 1)
        }

        // 4. Tasks: new ones are added; for known ones the newer version wins.
        val localTasks = tasks.getAll().associateBy { it.uid }
        val added = ArrayList<TaskEntity>()
        val changedLists = HashSet<String>()
        for (backup in data.tasks) {
            val listId = idOf.getValue(backup.listUid)
            val local = localTasks[backup.uid]
            result = when {
                local == null -> {
                    added += backup.toEntity(listId)
                    changedLists += backup.listUid
                    result.copy(tasksAdded = result.tasksAdded + 1)
                }
                backup.updatedAt > local.updatedAt -> {
                    tasks.update(backup.toEntity(listId).copy(id = local.id))
                    changedLists += backup.listUid
                    result.copy(tasksUpdated = result.tasksUpdated + 1)
                }
                else -> result.copy(unchanged = result.unchanged + 1)
            }
        }
        tasks.insertAll(added)
        result = result.copy(listsCombined = combined.count { it in changedLists })

        // 5. A task that isn't in Trash always has its list in use: bring such lists back.
        lists.trashedWithLiveTasks().forEach { repo.restoreListRow(it, now) }
        result
    }

    private fun BackupList.toEntity(sortOrder: Int, name: String) = ListEntity(
        uid = uid,
        name = name,
        sortOrder = sortOrder,
        isDefault = isDefault,
        createdAt = createdAt,
        updatedAt = updatedAt,
        trashedAt = trashedAt,
        trashBatch = trashBatch,
    )

    private fun BackupTask.toEntity(listId: Long) = TaskEntity(
        uid = uid,
        listId = listId,
        title = title,
        note = note,
        dueDate = dueDate,
        dueTime = dueTime,
        repeatType = repeatType,
        repeatInterval = repeatInterval,
        repeatWeekdays = repeatWeekdays,
        repeatAnchorDate = repeatAnchorDate,
        repeatIfMissed = repeatIfMissed,
        seriesUid = seriesUid,
        createdFromUid = createdFromUid,
        snoozedUntil = snoozedUntil,
        completedAt = completedAt,
        trashedAt = trashedAt,
        trashBatch = trashBatch,
        createdAt = createdAt,
        updatedAt = updatedAt,
        sortOrder = sortOrder,
    )

    private companion object {
        /** No list has this id: every list in use counts when checking a name. */
        const val NO_ID = -1L
    }
}
