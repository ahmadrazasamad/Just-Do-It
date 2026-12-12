package com.justdoit.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.LocalTime

/** How a task repeats. */
enum class RepeatType { NONE, DAILY, WEEKLY, MONTHLY, YEARLY }

/** "If I miss some": what happens when a repeating task is completed late. */
enum class IfMissed {
    /** Jump to the next date that's today or later. */
    SKIP,

    /** Every missed occurrence still counts, even if it's already in the past. */
    CATCH_UP,
}

/**
 * A task. One row per occurrence: every completed occurrence of a repeating task stays its own
 * row, with its original due date and time.
 *
 * Times are milliseconds since 1970 (UTC). The due date and time are a calendar date and a local
 * time, so they never shift with time zones.
 */
@Entity(
    tableName = "tasks",
    foreignKeys = [
        // A list that still has tasks can't be removed, and nothing ever cascades.
        ForeignKey(
            entity = ListEntity::class,
            parentColumns = ["id"],
            childColumns = ["list_id"],
            onDelete = ForeignKey.RESTRICT,
            onUpdate = ForeignKey.RESTRICT,
        ),
    ],
    indices = [
        Index(value = ["uid"], unique = true),
        // Main screen (All Tasks) and reminders: active tasks by due date and time.
        Index(value = ["trashed_at", "completed_at", "due_date", "due_time"]),
        // Main screen for one list.
        Index(value = ["list_id", "trashed_at", "completed_at", "due_date", "due_time"]),
        // Completed, newest first (all lists, or one list) and Trash by time.
        Index(value = ["trashed_at", "completed_at"]),
        Index(value = ["list_id", "trashed_at", "completed_at"]),
        // Trash grouped by delete action.
        Index(value = ["trash_batch"]),
        // Repeats: a series' occurrences, and the occurrence a completion created.
        Index(value = ["series_uid"]),
        Index(value = ["created_from_uid"]),
    ],
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** Permanent random id (UUID). Never changes; backups and Merge import use it. */
    val uid: String,
    @ColumnInfo(name = "list_id")
    val listId: Long,
    /** Trimmed, never blank, at most 150 visible characters. */
    val title: String,
    /** Trimmed, at most 255 visible characters; null = no note (never an empty string). */
    val note: String? = null,
    @ColumnInfo(name = "due_date")
    val dueDate: LocalDate,
    @ColumnInfo(name = "due_time")
    val dueTime: LocalTime,
    @ColumnInfo(name = "repeat_type", defaultValue = "NONE")
    val repeatType: RepeatType = RepeatType.NONE,
    /** Every N days/weeks/months/years. At least 1. */
    @ColumnInfo(name = "repeat_interval", defaultValue = "1")
    val repeatInterval: Int = 1,
    /** Weekly repeats: the chosen days, as bits (Monday = 1, Tuesday = 2, … Sunday = 64). */
    @ColumnInfo(name = "repeat_weekdays", defaultValue = "0")
    val repeatWeekdays: Int = 0,
    /** The date the schedule is pinned to (keeps "the 31st" and "29 February" across short months). */
    @ColumnInfo(name = "repeat_anchor_date")
    val repeatAnchorDate: LocalDate? = null,
    @ColumnInfo(name = "repeat_if_missed", defaultValue = "SKIP")
    val repeatIfMissed: IfMissed = IfMissed.SKIP,
    /** Shared by every occurrence of one repeating task. */
    @ColumnInfo(name = "series_uid")
    val seriesUid: String? = null,
    /** The occurrence whose completion created this one. */
    @ColumnInfo(name = "created_from_uid")
    val createdFromUid: String? = null,
    /** When a snoozed reminder fires again. */
    @ColumnInfo(name = "snoozed_until")
    val snoozedUntil: Long? = null,
    /** When the task was completed; null = active. */
    @ColumnInfo(name = "completed_at")
    val completedAt: Long? = null,
    /** When the task went to Trash; null = not in Trash. */
    @ColumnInfo(name = "trashed_at")
    val trashedAt: Long? = null,
    /** Which delete action put it in Trash. */
    @ColumnInfo(name = "trash_batch")
    val trashBatch: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long,
    /**
     * Changes only when the user changes the task (edit, complete, un-complete, snooze, move,
     * delete, restore); never on system actions. So updated = created means "untouched".
     */
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
    @ColumnInfo(name = "sort_order")
    val sortOrder: Long,
) {
    val isCompleted: Boolean get() = completedAt != null
    val isTrashed: Boolean get() = trashedAt != null
    val isActive: Boolean get() = completedAt == null && trashedAt == null
    val repeats: Boolean get() = repeatType != RepeatType.NONE
}
