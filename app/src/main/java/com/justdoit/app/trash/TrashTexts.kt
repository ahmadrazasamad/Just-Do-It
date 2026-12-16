package com.justdoit.app.trash

import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.ui.common.countOf
import com.justdoit.app.ui.common.number
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Texts about Trash, which depend on the "Empty Trash automatically" setting. */
object TrashTexts {
    private val KEEP_DAYS = TaskRepository.TRASH_KEEP_DAYS

    /** Added to "Moved to Trash" when Trash empties itself: " · permanently deleted in 30 days". */
    fun movedSuffix(autoEmpty: Boolean): String = if (autoEmpty) " · permanently deleted in $KEEP_DAYS days" else ""

    /** For confirmations: " Items in Trash are permanently deleted after 30 days." (nothing when set to Never). */
    fun afterDays(autoEmpty: Boolean): String = if (autoEmpty) " Items in Trash are permanently deleted after $KEEP_DAYS days." else ""

    /**
     * The countdown on an item in Trash, counted in calendar days:
     * "Deleted 26 days ago · permanently deleted in 4 days", or only "Deleted 26 days ago"
     * when Trash is never emptied automatically.
     */
    fun countdown(trashedAt: Long, today: LocalDate, zone: ZoneId, autoEmpty: Boolean): String {
        val deletedOn = Instant.ofEpochMilli(trashedAt).atZone(zone).toLocalDate()
        val ago = ChronoUnit.DAYS.between(deletedOn, today).coerceAtLeast(0)
        val deleted = when (ago) {
            0L -> "Deleted today"
            1L -> "Deleted yesterday"
            else -> "Deleted $ago days ago"
        }
        if (!autoEmpty) return deleted
        val left = KEEP_DAYS - ago
        val rest = when {
            left <= 0 -> "permanently deleted soon"
            left == 1L -> "permanently deleted in 1 day"
            else -> "permanently deleted in $left days"
        }
        return "$deleted · $rest"
    }
}

/**
 * The confirmation before a permanent delete. It always says how many completed tasks go:
 * "Permanently deletes 12 tasks, including 3 completed, and 1 list. This can't be undone."
 */
fun deleteForeverText(tasks: Int, completed: Int, lists: Int = 0): String {
    val parts = buildString {
        append(countOf(tasks, "task"))
        append(
            when {
                tasks == 0 -> ""
                completed == 0 -> " (none completed)"
                completed == tasks && tasks == 1 -> " (completed)"
                completed == tasks -> " (all completed)"
                else -> ", including ${number(completed)} completed"
            },
        )
        if (lists > 0) {
            // "12 tasks, including 3 completed, and 1 list" needs the comma; "4 tasks (all completed) and 2 lists" doesn't.
            if (tasks > 0 && completed in 1 until tasks) append(",")
            append(" and ${countOf(lists, "list")}")
        }
    }
    return "Permanently deletes $parts. This can't be undone."
}

/** Builds "Moved to Trash" messages with the current setting. */
@Singleton
class TrashNotice @Inject constructor(private val settings: SettingsStore) {
    val autoEmpty = settings.trashAutoEmpty

    /** "Moved to Trash" → "Moved to Trash · permanently deleted in 30 days" (unless set to Never). */
    suspend fun moved(text: String): String = text + TrashTexts.movedSuffix(settings.trashAutoEmptyNow())
}
