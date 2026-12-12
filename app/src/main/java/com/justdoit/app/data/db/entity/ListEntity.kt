package com.justdoit.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A list of tasks (e.g. "Personal", "Work").
 *
 * Times are milliseconds since 1970 (UTC). A list in Trash is hidden, not destroyed: it keeps its
 * row until Trash is emptied and no task points to it any more.
 */
@Entity(
    tableName = "lists",
    indices = [
        Index(value = ["uid"], unique = true),
        // The list switcher: lists not in Trash, in the user's order.
        Index(value = ["trashed_at", "sort_order"]),
    ],
)
data class ListEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Permanent random id (UUID). Never changes; backups and Merge import use it. */
    val uid: String,
    /** Trimmed, never blank, at most 50 visible characters. */
    val name: String,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Int,
    /** Exactly one list is the default (quick add from "All Tasks" goes there). */
    @ColumnInfo(name = "is_default")
    val isDefault: Boolean,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    /** Changes only when the user changes the list. */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    /** When the list went to Trash; null = in use. */
    @ColumnInfo(name = "trashed_at")
    val trashedAt: Long? = null,
    /** Which delete action put it in Trash (shared with the tasks deleted with it). */
    @ColumnInfo(name = "trash_batch")
    val trashBatch: String? = null,
) {
    val isTrashed: Boolean get() = trashedAt != null
}
