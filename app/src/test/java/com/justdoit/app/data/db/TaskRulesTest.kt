package com.justdoit.app.data.db

import com.justdoit.app.data.DataRule
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.Weekdays
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.db.entity.TaskEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** Tasks: text rules, repeats, un-completing, updated_at and reminders. Today is Fri 11 Dec 2026. */
@RunWith(RobolectricTestRunner::class)
class TaskRulesTest : DbTestBase() {

    private fun d(text: String) = LocalDate.parse(text)

    /** A weekly-on-Saturday task, due Sat 31 Jan 2026 unless said otherwise. */
    private suspend fun weekly(ifMissed: IfMissed, date: String = "2026-01-31"): TaskEntity =
        repo.addTask(
            draft(title = "Upload digital asset", date = date).copy(
                repeatType = RepeatType.WEEKLY,
                repeatWeekdays = Weekdays.of(LocalDate.parse(date).dayOfWeek),
                repeatIfMissed = ifMissed,
            ),
        )

    private suspend fun activeInSeries(task: TaskEntity): List<TaskEntity> =
        db.taskDao().activeInSeries(task.seriesUid!!)

    // ---- Text ---------------------------------------------------------------------------------

    @Test
    fun `title and note are trimmed, blank note is stored as no note`() = runBlocking {
        val task = repo.addTask(draft(title = "  Pay bill \n").copy(note = "   \n "))
        assertEquals("Pay bill", task.title)
        assertNull(task.note)
        assertNull(longQueryOrNull("SELECT note FROM tasks WHERE id = ${task.id}"))
    }

    @Test
    fun `blank or too long text is refused by the repository`() = runBlocking {
        for ((rule, block) in listOf<Pair<DataRule, suspend () -> Unit>>(
            DataRule.BLANK_TITLE to { repo.addTask(draft(title = "          ")) },
            DataRule.TITLE_TOO_LONG to { repo.addTask(draft(title = "t".repeat(151))) },
            DataRule.NOTE_TOO_LONG to { repo.addTask(draft().copy(note = "n".repeat(256))) },
            DataRule.WEEKLY_NEEDS_DAYS to { repo.addTask(draft().copy(repeatType = RepeatType.WEEKLY)) },
            DataRule.BAD_REPEAT_INTERVAL to { repo.addTask(draft().copy(repeatType = RepeatType.DAILY, repeatInterval = 0)) },
        )) {
            try {
                block()
                fail("Expected $rule")
            } catch (e: DataRuleException) {
                assertEquals(rule, e.rule)
            }
        }
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM tasks"))
    }

    @Test
    fun `due time is stored as hours and minutes`() = runBlocking {
        val task = repo.addTask(draft().copy(dueTime = LocalTime.of(14, 30, 59)))
        assertEquals(LocalTime.of(14, 30), repo.getTask(task.id)!!.dueTime)
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM tasks WHERE due_date = '2026-12-20' AND due_time = '14:30'"))
    }

    // ---- Repeats ------------------------------------------------------------------------------

    @Test
    fun `completing keeps the occurrence and creates the next one in the same series`() = runBlocking {
        val task = weekly(IfMissed.SKIP, date = "2026-12-12")
        val result = repo.completeTask(task.id)
        assertTrue(repo.getTask(task.id)!!.isCompleted)
        assertEquals(d("2026-12-12"), repo.getTask(task.id)!!.dueDate) // keeps its original due date
        val next = result.next!!
        assertEquals(d("2026-12-19"), next.dueDate)
        assertEquals(task.dueTime, next.dueTime)
        assertEquals(task.seriesUid, next.seriesUid)
        assertEquals(task.uid, next.createdFromUid)
        assertEquals(next.createdAt, next.updatedAt)
    }

    @Test
    fun `skip - a late completion jumps to today or later`() = runBlocking {
        val task = weekly(IfMissed.SKIP)
        assertEquals(d("2026-12-12"), repo.completeTask(task.id).next!!.dueDate)
    }

    @Test
    fun `catch up - a late completion creates the very next week, even in the past`() = runBlocking {
        val task = weekly(IfMissed.CATCH_UP)
        val next = repo.completeTask(task.id).next!!
        assertEquals(d("2026-02-07"), next.dueDate)
        assertEquals(d("2026-02-14"), repo.completeTask(next.id).next!!.dueDate)
        assertEquals(1, activeInSeries(task).size)
    }

    @Test
    fun `catch up - next date counts from the latest due date in the series`() = runBlocking {
        // 31 Jan is active (un-completed) and 7 Feb is already completed: completing 31 Jan
        // must create 14 Feb, not 7 Feb again.
        val jan31 = weekly(IfMissed.CATCH_UP)
        val feb7 = repo.completeTask(jan31.id).next!!
        time.advanceMinutes(1)
        repo.updateTask(feb7.id, draft(title = "Upload digital asset (edited)", date = "2026-02-07").copy(
            repeatType = RepeatType.WEEKLY, repeatWeekdays = Weekdays.of(DayOfWeek.SATURDAY), repeatIfMissed = IfMissed.CATCH_UP,
        ))
        repo.uncompleteTask(jan31.id) // 7 Feb was edited, so both stay
        assertEquals(2, activeInSeries(jan31).size)
        assertNull(repo.completeTask(feb7.id).next) // 31 Jan is still active: nothing new
        val next = repo.completeTask(jan31.id).next!!
        assertEquals(d("2026-02-14"), next.dueDate)
        assertEquals(1, activeInSeries(jan31).size)
    }

    @Test
    fun `skip - next date counts from the latest due date in the series`() = runBlocking {
        // Completed early: Fri 18 Dec done, 25 Dec created and edited, 18 Dec un-completed.
        val dec18 = weekly(IfMissed.SKIP, date = "2026-12-18")
        val dec25 = repo.completeTask(dec18.id).next!!
        assertEquals(d("2026-12-25"), dec25.dueDate)
        time.advanceMinutes(1)
        repo.snoozeTask(dec25.id, time.now + 600_000) // touched
        repo.uncompleteTask(dec18.id)
        assertNull(repo.completeTask(dec25.id).next)
        // Completing 18 Dec now must create 1 Jan, not 25 Dec again.
        assertEquals(d("2027-01-01"), repo.completeTask(dec18.id).next!!.dueDate)
    }

    @Test
    fun `trashed occurrences don't count for the latest due date`() = runBlocking {
        val jan31 = weekly(IfMissed.CATCH_UP)
        val feb7 = repo.completeTask(jan31.id).next!!
        val feb14 = repo.completeTask(feb7.id).next!!
        repo.trashTasks(listOf(feb7.id, feb14.id))
        // Only 31 Jan is left (completed); restoring it and completing again gives 7 Feb.
        repo.uncompleteTask(jan31.id)
        assertEquals(d("2026-02-07"), repo.completeTask(jan31.id).next!!.dueDate)
    }

    @Test
    fun `month-end rule through the repository`() = runBlocking {
        val task = repo.addTask(draft(date = "2026-01-31").copy(repeatType = RepeatType.MONTHLY, repeatIfMissed = IfMissed.CATCH_UP))
        val feb = repo.completeTask(task.id).next!!
        assertEquals(d("2026-02-28"), feb.dueDate)
        assertEquals(d("2026-03-31"), repo.completeTask(feb.id).next!!.dueDate)
    }

    @Test
    fun `un-completing removes the untouched next occurrence`() = runBlocking {
        val task = weekly(IfMissed.SKIP, date = "2026-12-12")
        val next = repo.completeTask(task.id).next!!
        assertEquals(next.id, repo.uncompleteTask(task.id))
        assertNull(repo.getTask(next.id))
        assertTrue(repo.getTask(task.id)!!.isActive)
        assertEquals(1, activeInSeries(task).size)
    }

    @Test
    fun `un-completing keeps a next occurrence that was edited, completed or trashed`() = runBlocking {
        // Edited
        val a = weekly(IfMissed.SKIP, date = "2026-12-12")
        val aNext = repo.completeTask(a.id).next!!
        time.advanceMinutes(1)
        repo.moveTask(aNext.id, list("Work").id)
        assertNull(repo.uncompleteTask(a.id))
        assertNotNull(repo.getTask(aNext.id))
        // Completed
        val b = weekly(IfMissed.SKIP, date = "2026-12-12")
        val bNext = repo.completeTask(b.id).next!!
        repo.completeTask(bNext.id)
        assertNull(repo.uncompleteTask(b.id))
        assertNotNull(repo.getTask(bNext.id))
        // Trashed
        val c = weekly(IfMissed.SKIP, date = "2026-12-12")
        val cNext = repo.completeTask(c.id).next!!
        repo.trashTasks(listOf(cNext.id))
        assertNull(repo.uncompleteTask(c.id))
        assertNotNull(repo.getTask(cNext.id))
    }

    @Test
    fun `a task that doesn't repeat creates nothing`() = runBlocking {
        val task = repo.addTask(draft())
        assertNull(repo.completeTask(task.id).next)
        assertNull(task.seriesUid)
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM tasks"))
    }

    // ---- updated_at ---------------------------------------------------------------------------

    @Test
    fun `user actions change updated_at`() = runBlocking {
        val task = repo.addTask(draft())
        assertEquals(task.createdAt, task.updatedAt)
        val actions = listOf<suspend () -> Unit>(
            { repo.updateTask(task.id, draft(title = "Edited")) },
            { repo.snoozeTask(task.id, time.now + 600_000) },
            { repo.moveTask(task.id, list("Work").id) },
            { repo.completeTask(task.id) },
            { repo.uncompleteTask(task.id) },
            { repo.trashTasks(listOf(task.id)) },
            { repo.restoreTasks(listOf(task.id)) },
        )
        for (action in actions) {
            val before = repo.getTask(task.id)!!.updatedAt
            time.advanceMinutes(1)
            action()
            assertNotEquals(before, repo.getTask(task.id)!!.updatedAt)
            assertEquals(time.now, repo.getTask(task.id)!!.updatedAt)
        }
    }

    @Test
    fun `rescheduling reminders changes nothing`() = runBlocking {
        val future = repo.addTask(draft(date = "2026-12-20", time = "09:00"))
        val past = repo.addTask(draft(date = "2026-12-10", time = "09:00"))
        val snoozed = repo.addTask(draft(date = "2026-12-11", time = "09:00"))
        repo.snoozeTask(snoozed.id, time.now + 600_000)
        val completed = repo.addTask(draft(date = "2026-12-21"))
        repo.completeTask(completed.id)
        val trashed = repo.addTask(draft(date = "2026-12-22"))
        repo.trashTasks(listOf(trashed.id))

        val before = longQuery("SELECT COUNT(*) FROM tasks")
        val updatedBefore = db.taskDao().getByIds(listOf(future.id, past.id, snoozed.id)).associate { it.id to it.updatedAt }
        val counterBefore = repo.changeCounter()
        time.advanceMinutes(5)

        val slots = repo.remindersToSchedule().associate { it.taskId to it.triggerAtMillis }

        assertEquals(
            mapOf(
                future.id to LocalDate.parse("2026-12-20").atTime(9, 0).toInstant(ZoneOffset.UTC).toEpochMilli(),
                snoozed.id to repo.getTask(snoozed.id)!!.snoozedUntil!!,
            ),
            slots,
        ) // the past one is overdue (no notification); completed and trashed don't remind
        assertEquals(counterBefore, repo.changeCounter())
        assertEquals(before, longQuery("SELECT COUNT(*) FROM tasks"))
        assertEquals(updatedBefore, db.taskDao().getByIds(listOf(future.id, past.id, snoozed.id)).associate { it.id to it.updatedAt })
    }

    @Test
    fun `trashed tasks can't be edited or completed`() = runBlocking {
        val task = repo.addTask(draft())
        repo.trashTasks(listOf(task.id))
        try {
            repo.completeTask(task.id)
            fail()
        } catch (e: DataRuleException) {
            assertEquals(DataRule.TASK_IN_TRASH, e.rule)
        }
    }

    @Test
    fun `snooze on a completed task does nothing, like Done`() = runBlocking {
        val task = repo.addTask(draft(title = "Pay rent"))
        repo.completeTask(task.id)
        val before = repo.getTask(task.id)!!
        time.advanceMinutes(5)

        repo.snoozeTask(task.id, time.now + 600_000)

        val after = repo.getTask(task.id)!!
        assertNull(after.snoozedUntil)
        assertEquals(before.updatedAt, after.updatedAt)
        assertEquals(before, after)
    }

    @Test
    fun `move, trash and restore work on more than 999 tasks at once`() = runBlocking {
        val ids = (1..1_200).map { repo.addTask(draft(title = "Task $it")).id }
        val work = list("Work")

        repo.moveTasks(ids, work.id)
        assertEquals(1_200L, longQuery("SELECT COUNT(*) FROM tasks WHERE list_id = ${work.id}"))
        repo.trashTasks(ids)
        assertEquals(1_200L, longQuery("SELECT COUNT(*) FROM tasks WHERE trashed_at IS NOT NULL"))
        repo.restoreTasks(ids)
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM tasks WHERE trashed_at IS NOT NULL"))
    }

    private fun longQueryOrNull(query: String): Long? =
        sql.query(query).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
}
