package com.justdoit.app.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.justdoit.app.data.db.entity.ListEntity
import kotlinx.coroutines.flow.Flow

/** Database access for lists. Rules (names, default, Trash) live in the repository. */
@Dao
interface ListDao {

    /** Lists in use (not in Trash), in the user's order. */
    @Query("SELECT * FROM lists WHERE trashed_at IS NULL ORDER BY sort_order, id")
    fun observeLists(): Flow<List<ListEntity>>

    @Query("SELECT * FROM lists WHERE trashed_at IS NULL ORDER BY sort_order, id")
    suspend fun getLists(): List<ListEntity>

    /** Lists in Trash, the ones that expire soonest first. */
    @Query("SELECT * FROM lists WHERE trashed_at IS NOT NULL ORDER BY trashed_at, id")
    fun observeTrashedLists(): Flow<List<ListEntity>>

    @Query("SELECT * FROM lists ORDER BY id")
    suspend fun getAll(): List<ListEntity>

    /** Lists in Trash that still have a task that isn't (Merge import brings these back). */
    @Query(
        """
        SELECT * FROM lists
        WHERE trashed_at IS NOT NULL
          AND EXISTS (SELECT 1 FROM tasks WHERE tasks.list_id = lists.id AND tasks.trashed_at IS NULL)
        """,
    )
    suspend fun trashedWithLiveTasks(): List<ListEntity>

    /** Replace import only, after its safety backup and after removing every task. */
    @Query("UPDATE lists SET is_default = 0")
    suspend fun clearDefaultForReplace()

    /** Replace import only (the default flag is cleared first: the default list can't be deleted). */
    @Query("DELETE FROM lists")
    suspend fun deleteAllForReplace(): Int

    @Query("SELECT * FROM lists WHERE id = :id")
    suspend fun getById(id: Long): ListEntity?

    @Query("SELECT * FROM lists WHERE uid = :uid")
    suspend fun getByUid(uid: String): ListEntity?

    @Query("SELECT * FROM lists WHERE is_default = 1")
    suspend fun getDefault(): ListEntity?

    @Query("SELECT MAX(sort_order) FROM lists")
    suspend fun maxSortOrder(): Int?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(list: ListEntity): Long

    @Update(onConflict = OnConflictStrategy.ABORT)
    suspend fun update(list: ListEntity)

    @Query("UPDATE lists SET is_default = 0, updated_at = :now WHERE is_default = 1")
    suspend fun clearDefault(now: Long)

    @Query("UPDATE lists SET sort_order = :sortOrder, updated_at = :now WHERE id = :id")
    suspend fun setSortOrder(id: Long, sortOrder: Int, now: Long)

    /**
     * Permanently removes lists that went to Trash before [before] and that no task points to
     * any more. Tasks are always removed first (see the repository), so this never fails on the
     * foreign key, and a deleted list stays as long as any of its tasks remain.
     */
    @Query(
        """
        DELETE FROM lists
        WHERE trashed_at IS NOT NULL AND trashed_at < :before
          AND is_default = 0
          AND NOT EXISTS (SELECT 1 FROM tasks WHERE tasks.list_id = lists.id)
        """,
    )
    suspend fun deleteTrashedWithoutTasks(before: Long): Int

    /** Permanently removes the lists of one Trash batch, once no task points to them. */
    @Query(
        """
        DELETE FROM lists
        WHERE trash_batch = :batch AND trashed_at IS NOT NULL
          AND is_default = 0
          AND NOT EXISTS (SELECT 1 FROM tasks WHERE tasks.list_id = lists.id)
        """,
    )
    suspend fun deleteTrashedBatchWithoutTasks(batch: String): Int

    @Query(
        """
        SELECT COUNT(*) FROM lists
        WHERE trashed_at IS NOT NULL AND trashed_at < :before
          AND is_default = 0
          AND NOT EXISTS (
              SELECT 1 FROM tasks
              WHERE tasks.list_id = lists.id
                AND NOT (tasks.trashed_at IS NOT NULL AND tasks.trashed_at < :before)
          )
        """,
    )
    suspend fun countDeletableTrashed(before: Long): Int
}
