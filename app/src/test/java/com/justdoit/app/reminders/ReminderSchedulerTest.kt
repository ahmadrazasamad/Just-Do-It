package com.justdoit.app.reminders

import android.app.AlarmManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.db.DbTestBase
import com.justdoit.app.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit

/**
 * The scheduler against a real (in-memory) database and Robolectric's alarm manager.
 * Now is Fri 11 Dec 2026, 10:00 UTC.
 */
@RunWith(RobolectricTestRunner::class)
class ReminderSchedulerTest : DbTestBase() {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val alarms get() = shadowOf(context.getSystemService(AlarmManager::class.java))

    private fun scheduler(): ReminderScheduler {
        val notifications = ReminderNotifications(context)
        return ReminderScheduler(context, repo, SettingsStore(context), notifications, time)
    }

    /**
     * Task reminder alarms set, counted by what they are (not "all alarms minus the summary"),
     * so the count doesn't depend on any other alarm being there.
     */
    private fun taskAlarms(): Int =
        alarms.scheduledAlarms.count { shadowOf(it.operation).savedIntent.action == ReminderReceiver.ACTION_FIRE }

    @Test
    fun onlyFutureActiveTasksGetAnAlarm() = runBlocking {
        repo.addTask(draft(title = "Later today", date = "2026-12-11", time = "18:00"))
        repo.addTask(draft(title = "Next week", date = "2026-12-18", time = "09:00"))
        repo.addTask(draft(title = "This morning", date = "2026-12-11", time = "08:00")) // overdue: no alarm
        val done = repo.addTask(draft(title = "Done", date = "2026-12-12", time = "09:00"))
        repo.completeTask(done.id)
        val trashed = repo.addTask(draft(title = "Deleted", date = "2026-12-12", time = "09:00"))
        repo.trashTasks(listOf(trashed.id))

        scheduler().sync()

        assertEquals(2, taskAlarms())
    }

    @Test
    fun completingATaskRemovesItsAlarmAndSnoozeAddsOne() = runBlocking {
        val task = repo.addTask(draft(title = "Call the bank", date = "2026-12-11", time = "18:00"))
        val scheduler = scheduler()
        scheduler.sync()
        assertEquals(1, taskAlarms())

        repo.completeTask(task.id)
        scheduler.sync()
        assertEquals(0, taskAlarms())

        // An overdue task snoozed for 10 minutes reminds again.
        val overdue = repo.addTask(draft(title = "Pay internet bill", date = "2026-12-11", time = "09:00"))
        scheduler.sync()
        assertEquals(0, taskAlarms())
        repo.snoozeTask(overdue.id, time.now + TimeUnit.MINUTES.toMillis(10))
        scheduler.sync()
        assertEquals(1, taskAlarms())
    }

    @Test
    fun completingARepeatingTaskSchedulesTheNextOccurrence() = runBlocking {
        val daily = repo.addTask(
            draft(title = "Water the plants", date = "2026-12-11", time = "18:00")
                .copy(repeatType = com.justdoit.app.data.db.entity.RepeatType.DAILY),
        )
        val scheduler = scheduler()
        repo.completeTask(daily.id)
        scheduler.sync()

        // The next one (Sat 12 Dec, 18:00) is the only alarm.
        val next = repo.observeActive().first().single()
        assertEquals(java.time.LocalDate.of(2026, 12, 12), next.dueDate)
        assertEquals(1, taskAlarms())
    }

    @Test
    fun dailySummaryListsOverdueThenTheRestOfToday() = runBlocking {
        // It's Fri 11 Dec, 10:00.
        repo.addTask(draft(title = "Evening call", date = "2026-12-11", time = "18:00"))
        repo.addTask(draft(title = "Upload digital asset", date = "2026-12-05", time = "20:00"))
        repo.addTask(draft(title = "Pay internet bill", date = "2026-12-11", time = "09:00"))
        repo.addTask(draft(title = "Lunch", date = "2026-12-11", time = "13:00"))
        repo.addTask(draft(title = "Tomorrow", date = "2026-12-12", time = "08:00"))
        val done = repo.addTask(draft(title = "Already done", date = "2026-12-10", time = "09:00"))
        val doneToday = repo.addTask(draft(title = "Done today", date = "2026-12-11", time = "15:00"))
        repo.completeTask(done.id)
        repo.completeTask(doneToday.id)
        val trashed = repo.addTask(draft(title = "Trashed", date = "2026-12-11", time = "16:00"))
        repo.trashTasks(listOf(trashed.id))

        val summary = repo.dailySummary()
        assertEquals(listOf("Upload digital asset", "Pay internet bill"), summary.overdue.map { it.title })
        assertEquals(listOf("Lunch", "Evening call"), summary.dueToday.map { it.title })
    }

    @Test
    fun dailySummaryIsEmptyWithNothingOverdueOrDueToday() = runBlocking {
        repo.addTask(draft(title = "Tomorrow", date = "2026-12-12", time = "08:00"))
        assertTrue(repo.dailySummary().isEmpty)
    }
}
