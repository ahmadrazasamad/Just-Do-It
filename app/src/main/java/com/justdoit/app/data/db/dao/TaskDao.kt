package com.justdoit.app.data.db.dao

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.justdoit.app.data.db.entity.TaskEntity
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

/** Counts for a confirmation message, e.g. "Moves 12 active and 340 completed tasks to Trash". */
data class TaskCounts(val total: Int, val completed: Int) {
    val active: Int get() = total - completed
}

/** Active tasks in one list (for the counts in the drawer). */
data class ListTaskCount(
    @androidx.room.ColumnInfo(name = "list_id") val listId: Long,
    val count: Int,
)

/**
 * Database access for tasks. Rules (repeat, Trash batches, validation) live in the repository.
 * Each query is written so that one of the indexes on [TaskEntity] serves it.
 */
@Dao
interface TaskDao {

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(task: TaskEntity): Long

    /** Many tasks in one call (imports): much quicker than one [insert] call per task. */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(tasks: List<TaskEntity>)

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(task: TaskEntity)

    /** Every task (active, completed and in Trash), for backups. */
    @Query("SELECT * FROM tasks ORDER BY id")
    suspend fun getAll(): List<TaskEntity>

    /** Replace import only, after its safety backup: removes every task. */
    @Query("DELETE FROM tasks")
    suspend fun deleteAllForReplace(): Int

    @Query("SELECT * FROM tasks WHERE id = :id")
    suspend fun getById(id: Long): TaskEntity?

    @Query("SELECT * FROM tasks WHERE id = :id")
    fun observeById(id: Long): Flow<TaskEntity?>

    @Query("SELECT * FROM tasks WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<TaskEntity>

    @Query("SELECT * FROM tasks WHERE uid = :uid")
    suspend fun getByUid(uid: String): TaskEntity?

    @Query("SELECT MAX(sort_order) FROM tasks")
    suspend fun maxSortOrder(): Long?

    // ---- Main screen: active tasks by due date and time -------------------------------------

    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NULL AND completed_at IS NULL
        ORDER BY due_date, due_time, sort_order, id
        """,
    )
    fun observeActive(): Flow<List<TaskEntity>>

    @Query(
        """
        SELECT * FROM tasks
        WHERE list_id = :listId AND trashed_at IS NULL AND completed_at IS NULL
        ORDER BY due_date, due_time, sort_order, id
        """,
    )
    fun observeActiveInList(listId: Long): Flow<List<TaskEntity>>

    @Query("SELECT list_id, COUNT(*) AS count FROM tasks WHERE trashed_at IS NULL AND completed_at IS NULL GROUP BY list_id")
    fun observeActiveCounts(): Flow<List<ListTaskCount>>

    /** The first [limit] active tasks by due date and time (the widget shows only so many). */
    @Query("SELECT * FROM tasks WHERE trashed_at IS NULL AND completed_at IS NULL ORDER BY due_date, due_time, sort_order, id LIMIT :limit")
    fun observeActiveFirst(limit: Int): Flow<List<TaskEntity>>

    /** How many active tasks there are. */
    @Query("SELECT COUNT(*) FROM tasks WHERE trashed_at IS NULL AND completed_at IS NULL")
    fun observeActiveCount(): Flow<Int>

    /** Every active task (for scheduling reminders). Reading only: it never changes a task. */
    @Query("SELECT * FROM tasks WHERE trashed_at IS NULL AND completed_at IS NULL ORDER BY due_date, due_time, id")
    suspend fun getActive(): List<TaskEntity>

    /** Active tasks due between two days, or whose snooze ends between two moments. */
    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NULL AND completed_at IS NULL
          AND ((due_date BETWEEN :firstDay AND :lastDay) OR (snoozed_until BETWEEN :snoozedFrom AND :snoozedTo))
        """,
    )
    suspend fun getActiveDueOrSnoozedBetween(firstDay: LocalDate, lastDay: LocalDate, snoozedFrom: Long, snoozedTo: Long): List<TaskEntity>

    // ---- Completed, newest first -------------------------------------------------------------

    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NULL AND completed_at IS NOT NULL
        ORDER BY completed_at DESC, id DESC
        """,
    )
    fun observeCompleted(): Flow<List<TaskEntity>>

    @Query(
        """
        SELECT * FROM tasks
        WHERE list_id = :listId AND trashed_at IS NULL AND completed_at IS NOT NULL
        ORDER BY completed_at DESC, id DESC
        """,
    )
    fun observeCompletedInList(listId: Long): Flow<List<TaskEntity>>

    // Completed screen: pages of completed tasks (Paging 3), newest first. Without a search,
    // one query per case so each can use its index.

    @Query("SELECT * FROM tasks WHERE trashed_at IS NULL AND completed_at IS NOT NULL ORDER BY completed_at DESC, id DESC")
    fun pageCompleted(): PagingSource<Int, TaskEntity>

    @Query(
        """
        SELECT * FROM tasks
        WHERE list_id = :listId AND trashed_at IS NULL AND completed_at IS NOT NULL
        ORDER BY completed_at DESC, id DESC
        """,
    )
    fun pageCompletedInList(listId: Long): PagingSource<Int, TaskEntity>

    @Query(
        """
        SELECT tasks.* FROM tasks
        JOIN tasks_fts ON tasks.id = tasks_fts.rowid
        WHERE tasks_fts MATCH :match
          AND tasks.trashed_at IS NULL AND tasks.completed_at IS NOT NULL
          AND (:listId IS NULL OR tasks.list_id = :listId)
        ORDER BY tasks.completed_at DESC, tasks.id DESC
        """,
    )
    fun pageCompletedMatching(match: String, listId: Long?): PagingSource<Int, TaskEntity>

    // ---- Trash -------------------------------------------------------------------------------

    /** Everything in Trash, the items that expire soonest first. */
    @Query("SELECT * FROM tasks WHERE trashed_at IS NOT NULL ORDER BY trashed_at, id")
    fun observeTrash(): Flow<List<TaskEntity>>

    @Query("SELECT * FROM tasks WHERE trash_batch = :batch ORDER BY id")
    suspend fun getByTrashBatch(batch: String): List<TaskEntity>

    /** Moves a list's tasks (active and completed) to Trash, as one batch. */
    @Query(
        """
        UPDATE tasks SET trashed_at = :now, trash_batch = :batch, updated_at = :now
        WHERE list_id = :listId AND trashed_at IS NULL
        """,
    )
    suspend fun trashAllInList(listId: Long, batch: String, now: Long): Int

    @Query(
        """
        UPDATE tasks SET trashed_at = NULL, trash_batch = NULL, updated_at = :now
        WHERE trash_batch = :batch
        """,
    )
    suspend fun restoreBatch(batch: String, now: Long): Int

    @Query(
        """
        SELECT COUNT(*) AS total, COALESCE(SUM(completed_at IS NOT NULL), 0) AS completed
        FROM tasks WHERE list_id = :listId AND trashed_at IS NULL
        """,
    )
    suspend fun countInList(listId: Long): TaskCounts

    @Query(
        """
        SELECT COUNT(*) AS total, COALESCE(SUM(completed_at IS NOT NULL), 0) AS completed
        FROM tasks WHERE trashed_at IS NOT NULL AND trashed_at < :before
        """,
    )
    suspend fun countTrashedBefore(before: Long): TaskCounts

    /**
     * Permanently deletes tasks that went to Trash before [before]. The `trashed_at IS NOT NULL`
     * condition means active and completed tasks can never be touched.
     */
    @Query("DELETE FROM tasks WHERE trashed_at IS NOT NULL AND trashed_at < :before")
    suspend fun deleteTrashedBefore(before: Long): Int

    /** Permanently deletes the given tasks, but only those in Trash. */
    @Query("DELETE FROM tasks WHERE id IN (:ids) AND trashed_at IS NOT NULL")
    suspend fun deleteTrashedByIds(ids: List<Long>): Int

    @Query(
        """
        SELECT COUNT(*) AS total, COALESCE(SUM(completed_at IS NOT NULL), 0) AS completed
        FROM tasks WHERE id IN (:ids) AND trashed_at IS NOT NULL
        """,
    )
    suspend fun countTrashedByIds(ids: List<Long>): TaskCounts

    /** Permanently deletes the tasks of one Trash batch (still in Trash). */
    @Query("DELETE FROM tasks WHERE trash_batch = :batch AND trashed_at IS NOT NULL")
    suspend fun deleteTrashedBatch(batch: String): Int

    @Query(
        """
        SELECT COUNT(*) AS total, COALESCE(SUM(completed_at IS NOT NULL), 0) AS completed
        FROM tasks WHERE trash_batch = :batch AND trashed_at IS NOT NULL
        """,
    )
    suspend fun countTrashedBatch(batch: String): TaskCounts

    /** Used only to remove an untouched next occurrence when its predecessor is un-completed. */
    @Query("DELETE FROM tasks WHERE id = :id AND completed_at IS NULL AND trashed_at IS NULL AND updated_at = created_at")
    suspend fun deleteUntouchedOccurrence(id: Long): Int

    // ---- Repeats -----------------------------------------------------------------------------

    @Query("SELECT * FROM tasks WHERE series_uid = :seriesUid AND trashed_at IS NULL AND completed_at IS NULL")
    suspend fun activeInSeries(seriesUid: String): List<TaskEntity>

    /** The latest due date in a series, counting active and completed occurrences, not trashed. */
    @Query("SELECT MAX(due_date) FROM tasks WHERE series_uid = :seriesUid AND trashed_at IS NULL")
    suspend fun latestDueDateInSeries(seriesUid: String): LocalDate?

    @Query("SELECT * FROM tasks WHERE created_from_uid = :uid")
    suspend fun createdFrom(uid: String): List<TaskEntity>

    // ---- Search (text + status + list in one query) ------------------------------------------

    /**
     * Full-text search. [match] is an FTS4 query built by SearchQuery; [status] is a
     * SearchStatus name; [listId] null = all lists. FTS finds the matching rows first, then the
     * status and list filters narrow them down.
     */
    @Query(
        """
        SELECT tasks.* FROM tasks
        JOIN tasks_fts ON tasks.id = tasks_fts.rowid
        WHERE tasks_fts MATCH :match
          AND (:listId IS NULL OR tasks.list_id = :listId)
          AND CASE :status
                WHEN 'ALL' THEN tasks.trashed_at IS NULL
                WHEN 'ACTIVE' THEN tasks.trashed_at IS NULL AND tasks.completed_at IS NULL
                WHEN 'COMPLETED' THEN tasks.trashed_at IS NULL AND tasks.completed_at IS NOT NULL
                WHEN 'TRASH' THEN tasks.trashed_at IS NOT NULL
                ELSE 0
              END
        ORDER BY tasks.due_date DESC, tasks.due_time DESC, tasks.id DESC
        LIMIT :limit
        """,
    )
    suspend fun search(match: String, status: String, listId: Long?, limit: Int): List<TaskEntity>

    // Search with an empty box: the same filters without the text. One query per status, so
    // each uses its index.

    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NULL AND (:listId IS NULL OR list_id = :listId)
        ORDER BY due_date DESC, due_time DESC, id DESC LIMIT :limit
        """,
    )
    suspend fun browseNotTrashed(listId: Long?, limit: Int): List<TaskEntity>

    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NULL AND completed_at IS NULL AND (:listId IS NULL OR list_id = :listId)
        ORDER BY due_date, due_time, sort_order, id LIMIT :limit
        """,
    )
    suspend fun browseActive(listId: Long?, limit: Int): List<TaskEntity>

    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NULL AND completed_at IS NOT NULL AND (:listId IS NULL OR list_id = :listId)
        ORDER BY completed_at DESC, id DESC LIMIT :limit
        """,
    )
    suspend fun browseCompleted(listId: Long?, limit: Int): List<TaskEntity>

    @Query(
        """
        SELECT * FROM tasks
        WHERE trashed_at IS NOT NULL AND (:listId IS NULL OR list_id = :listId)
        ORDER BY trashed_at, id LIMIT :limit
        """,
    )
    suspend fun browseTrash(listId: Long?, limit: Int): List<TaskEntity>
}
