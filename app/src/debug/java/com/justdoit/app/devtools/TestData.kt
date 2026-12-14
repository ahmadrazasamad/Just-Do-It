package com.justdoit.app.devtools

import android.util.Log
import androidx.room.withTransaction
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.JustDoItDatabase
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.reminders.ReminderScheduler
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Made-up tasks for testing (debug builds only).
 *
 * Every task made here has a uid (and, for repeats, a series id) starting with [MARK], so
 * [removeAll] deletes exactly these and never one of the user's own tasks. A repeating test task
 * that's completed creates its next occurrence in the same series, so that one goes too.
 *
 * The ids are still proper UUIDs (backups refuse anything else), just with a fixed first part:
 * a random UUID starts with "d0d0d0d0" about once in four billion.
 */
@Singleton
class TestData @Inject constructor(
    private val db: JustDoItDatabase,
    private val scheduler: ReminderScheduler,
    private val time: TimeSource,
) {
    /** Adds [count] tasks: 60% active (from 60 days ago to a year ahead), 35% completed, 5% in Trash. */
    suspend fun addSpeedTestTasks(count: Int = 20_000, onProgress: (Int) -> Unit = {}): Long {
        val started = System.nanoTime()
        val lists = lists()
        val today = time.today()
        val now = time.nowMillis()
        val zone = time.zone()
        val random = Random(42)
        var order = (db.taskDao().maxSortOrder() ?: 0L) + 1
        val chunk = 1_000
        var made = 0
        while (made < count) {
            val n = minOf(chunk, count - made)
            val batch = ArrayList<TaskEntity>(n)
            repeat(n) { i ->
                val k = made + i
                val kind = k % 20 // 0..11 active, 12..18 completed, 19 trashed
                val due = when {
                    kind < 12 -> today.plusDays(random.nextLong(-60, 366))
                    else -> today.minusDays(random.nextLong(1, 730))
                }
                val dueTime = LocalTime.of(random.nextInt(6, 23), random.nextInt(0, 12) * 5)
                val repeats = kind < 12 && random.nextInt(10) == 0
                val repeatType = if (repeats) RepeatType.entries[1 + random.nextInt(4)] else RepeatType.NONE
                batch.add(
                    TaskEntity(
                        uid = markedUuid(),
                        listId = lists[random.nextInt(lists.size)].id,
                        title = "${TITLES[random.nextInt(TITLES.size)]} #${k + 1}",
                        note = if (random.nextInt(4) == 0) NOTES[random.nextInt(NOTES.size)] else null,
                        dueDate = due,
                        dueTime = dueTime,
                        repeatType = repeatType,
                        repeatWeekdays = if (repeatType == RepeatType.WEEKLY) weekdayBit(due) else 0,
                        repeatAnchorDate = if (repeats) due else null,
                        seriesUid = if (repeats) markedUuid() else null,
                        completedAt = if (kind in 12..18) millis(due.plusDays(random.nextLong(0, 3)), dueTime, zone) else null,
                        trashedAt = if (kind == 19) now - random.nextLong(0, 29L * DAY) else null,
                        trashBatch = if (kind == 19) markedUuid() else null,
                        createdAt = now,
                        updatedAt = now,
                        sortOrder = order++,
                    ),
                )
            }
            db.taskDao().insertAll(batch)
            made += n
            onProgress(made)
        }
        scheduler.sync()
        val ms = (System.nanoTime() - started) / 1_000_000
        Log.i(TAG, "Added $count speed-test tasks in $ms ms")
        return ms
    }

    /** A few dozen realistic tasks around today, for the README screenshots. */
    suspend fun addSampleTasks(): Int {
        val lists = lists()
        fun list(name: String): ListEntity =
            lists.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: lists.first { it.isDefault }
        val today = time.today()
        val now = time.nowMillis()
        val zone = time.zone()
        var order = (db.taskDao().maxSortOrder() ?: 0L) + 1
        var made = 0
        db.withTransaction {
            SAMPLES.forEach { s ->
                val due = today.plusDays(s.day.toLong())
                val dueTime = LocalTime.parse(s.time)
                val series = if (s.repeat != RepeatType.NONE) markedUuid() else null
                val trashed = s.trashedDaysAgo?.let { now - it * DAY }
                db.taskDao().insert(
                    TaskEntity(
                        uid = markedUuid(),
                        listId = list(s.list).id,
                        title = s.title,
                        note = s.note,
                        dueDate = due,
                        dueTime = dueTime,
                        repeatType = s.repeat,
                        repeatWeekdays = if (s.repeat == RepeatType.WEEKLY && s.weekdays == 0) weekdayBit(due) else s.weekdays,
                        repeatAnchorDate = if (series != null) due else null,
                        seriesUid = series,
                        completedAt = s.doneDaysAfterDue?.let { millis(due.plusDays(it.toLong()), dueTime.plusMinutes(40), zone) },
                        trashedAt = trashed,
                        trashBatch = trashed?.let { markedUuid() },
                        createdAt = now,
                        updatedAt = now,
                        sortOrder = order++,
                    ),
                )
                made++
            }
        }
        scheduler.sync()
        return made
    }

    /** How many test tasks there are now. */
    suspend fun count(): Int = db.withTransaction {
        db.openHelper.readableDatabase.query(COUNT_SQL).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
    }

    /** Deletes every test task (and nothing else). Returns how many went. */
    suspend fun removeAll(): Int {
        val before = count()
        db.withTransaction { db.openHelper.writableDatabase.execSQL(DELETE_SQL) }
        scheduler.sync()
        Log.i(TAG, "Removed $before test tasks")
        return before
    }

    private suspend fun lists(): List<ListEntity> = db.listDao().getLists().filter { !it.isTrashed }.ifEmpty {
        error("No lists to put test tasks in")
    }

    /** A UUID whose first part is [MARK]. */
    private fun markedUuid(): String = MARK + UUID.randomUUID().toString().substringAfter('-')

    /** A weekly repeat on the due date's own weekday (Monday = 1 … Sunday = 64). */
    private fun weekdayBit(date: LocalDate): Int = 1 shl (date.dayOfWeek.value - 1)

    private fun millis(date: LocalDate, at: LocalTime, zone: ZoneId): Long =
        date.atTime(at).atZone(zone).toInstant().toEpochMilli()

    private data class Sample(
        val title: String,
        val list: String,
        val day: Int,
        val time: String,
        val note: String? = null,
        val repeat: RepeatType = RepeatType.NONE,
        val weekdays: Int = 0,
        val doneDaysAfterDue: Int? = null,
        val trashedDaysAgo: Long? = null,
    )

    companion object {
        const val MARK = "d0d0d0d0-"
        private const val TAG = "DevTools"
        private const val DAY = 24L * 60 * 60 * 1000
        private const val WHERE = "uid LIKE '$MARK%' OR series_uid LIKE '$MARK%'"
        private const val COUNT_SQL = "SELECT COUNT(*) FROM tasks WHERE $WHERE"
        private const val DELETE_SQL = "DELETE FROM tasks WHERE $WHERE"

        private val TITLES = listOf(
            "Call the bank", "Buy groceries", "Reply to emails", "Clean the kitchen", "Read a chapter",
            "Pay the internet bill", "Book a doctor's visit", "Water the plants", "Back up the laptop",
            "Plan the weekend", "Fix the bike tyre", "Prepare slides", "Review the budget", "Go for a run",
            "Write the weekly report", "Order printer ink", "Renew the car insurance", "Practise typing",
        )
        private val NOTES = listOf(
            "Remember to take the receipt.", "Ask about the new plan.", "Check the price online first.",
            "Bring the charger and the notebook.", "Twenty minutes is enough.",
        )

        // Mon=1, Tue=2, Wed=4, Thu=8, Fri=16
        private val SAMPLES = listOf(
            Sample("Pay the electricity bill", "Personal", -1, "18:00", note = "Due before the 15th."),
            Sample("Send the project proposal", "Work", -2, "11:00"),
            Sample("Team stand-up", "Work", 0, "10:00", repeat = RepeatType.WEEKLY, weekdays = 31),
            Sample("Buy milk and bread", "Shopping", 0, "17:30"),
            Sample("Evening walk", "Personal", 0, "19:30", repeat = RepeatType.DAILY),
            Sample("Water the plants", "Default", 0, "21:00", repeat = RepeatType.DAILY),
            Sample("Upload the assignment", "Education", 1, "09:00", note = "Chapter 4 questions, PDF only."),
            Sample("Dentist appointment", "Personal", 1, "16:00"),
            Sample("Call the plumber", "Default", 1, "18:30"),
            Sample("Renew the passport", "Personal", 3, "11:30"),
            Sample("Quarterly report draft", "Work", 5, "15:00", note = "Use last quarter's template."),
            Sample("Study for the quiz", "Education", 6, "20:00"),
            Sample("Pay rent", "Personal", 9, "10:00", repeat = RepeatType.MONTHLY),
            Sample("Noise-cancelling headphones", "Wishlist", 20, "12:00"),
            Sample("Read 'The Pragmatic Programmer'", "Wishlist", 30, "21:00"),
            Sample("Weekly grocery run", "Shopping", 4, "11:00", repeat = RepeatType.WEEKLY, weekdays = 0),
            // Completed (one of them late, so Completed shows both dates)
            Sample("Book train tickets", "Personal", -1, "12:00", doneDaysAfterDue = 0),
            Sample("Submit the lab report", "Education", -3, "09:00", doneDaysAfterDue = 2),
            Sample("Code review for the login screen", "Work", -1, "14:00", doneDaysAfterDue = 0),
            Sample("Buy a birthday card", "Shopping", -2, "17:00", doneDaysAfterDue = 0),
            Sample("Clean the desk", "Default", -4, "19:00", doneDaysAfterDue = 1),
            // In Trash
            Sample("Old gym plan", "Personal", -10, "07:00", trashedDaysAgo = 3),
            Sample("Draft blog post", "Work", -6, "13:00", trashedDaysAgo = 12),
        )
    }
}
