package com.justdoit.app.reminders

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.db.DbTestBase
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.speech.SpeechRequests
import com.justdoit.app.speech.SpeechWaiting
import com.justdoit.app.speech.SpeechWakeLock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * What the reminder alarms and the notification buttons do, against a real (in-memory)
 * database. Now is Fri 11 Dec 2026, 10:00 UTC.
 *
 * Runs on a plain Application, not the app's own: the app's start-up sync (on its own, empty
 * database) removes shown reminders it doesn't know, and when it ran mid-test it removed this
 * test's notifications (same cause as QA-015).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ReminderActionsTest : DbTestBase() {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private lateinit var settings: SettingsStore
    private lateinit var notifications: ReminderNotifications
    private lateinit var scheduler: ReminderScheduler
    private lateinit var summaries: DailySummaryPoster
    private lateinit var actions: ReminderActions

    @Before
    fun setUp() = runBlocking {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        settings = SettingsStore(context)
        settings.setReadAloud(false) // speech has its own tests
        settings.setSummaryShownOn(java.time.LocalDate.of(2000, 1, 1)) // the settings file outlives a test
        notifications = ReminderNotifications(context).also { it.createChannels() }
        scheduler = ReminderScheduler(context, repo, settings, notifications, time)
        val speech = SpeechRequests(context, settings, SpeechWaiting(context, time), SpeechWakeLock(context))
        summaries = DailySummaryPoster(repo, settings, notifications, speech, time)
        actions = ReminderActions(repo, scheduler, notifications, summaries, time, speech)
    }

    private fun shown() = shadowOf(context.getSystemService(NotificationManager::class.java)).activeNotifications

    private suspend fun done(id: Long) = actions.handle(ReminderReceiver.intent(context, ReminderReceiver.ACTION_DONE, id))
    private suspend fun snooze(id: Long) = actions.handle(ReminderReceiver.intent(context, ReminderReceiver.ACTION_SNOOZE, id))

    private suspend fun refused(block: suspend () -> Unit) {
        try {
            block()
            fail("expected the data rules to refuse")
        } catch (_: DataRuleException) {
            // The receiver logs it and does nothing.
        }
    }

    @Test
    fun doneAndSnoozeOnACompletedTaskChangeNothing() = runBlocking {
        val task = repo.addTask(draft(title = "Pay rent", date = "2026-12-11", time = "09:00"))
        repo.completeTask(task.id)
        val before = repo.getTask(task.id)!!
        time.advanceMinutes(5)

        done(task.id)
        snooze(task.id)

        assertEquals(before, repo.getTask(task.id))
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM tasks"))
    }

    @Test
    fun doneAndSnoozeOnATrashedTaskAreRefused() = runBlocking {
        val task = repo.addTask(draft(title = "Old idea"))
        repo.trashTasks(listOf(task.id))
        val before = repo.getTask(task.id)!!
        time.advanceMinutes(5)

        refused { done(task.id) }
        refused { snooze(task.id) }

        assertEquals(before, repo.getTask(task.id))
    }

    @Test
    fun doneAndSnoozeOnAGoneTaskAreRefused() = runBlocking {
        refused { done(999) }
        refused { snooze(999) }
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM tasks"))
    }

    @Test
    fun remindersAndTheSummaryDontChangeUpdatedAt() = runBlocking {
        val due = repo.addTask(draft(title = "Call the bank", date = "2026-12-11", time = "10:05"))
        val overdue = repo.addTask(draft(title = "Pay internet bill", date = "2026-12-10", time = "09:00"))
        val before = listOf(due, overdue).map { repo.getTask(it.id)!!.updatedAt }
        scheduler.sync()
        time.advanceMinutes(5)

        actions.handle(ReminderReceiver.fireIntent(context, due.id, repo.reminderAt(due)))
        actions.handle(ReminderReceiver.summaryIntent(context))
        scheduler.sync()

        assertEquals(before, listOf(due, overdue).map { repo.getTask(it.id)!!.updatedAt })
        assertEquals(2, shown().size) // the reminder and the summary
    }

    @Test
    fun remindersAtTheSameMinuteArePostedTogether() = runBlocking {
        val a = repo.addTask(draft(title = "Take medicine", date = "2026-12-11", time = "10:05"))
        val b = repo.addTask(draft(title = "Feed the cat", date = "2026-12-11", time = "10:05"))
        val c = repo.addTask(draft(title = "Water plants", date = "2026-12-11", time = "10:05"))
        val later = repo.addTask(draft(title = "Lunch", date = "2026-12-11", time = "13:00"))
        scheduler.sync()
        time.advanceMinutes(5)

        // A's alarm comes first: B and C appear with it, not after a sync each.
        assertTrue(actions.handle(ReminderReceiver.fireIntent(context, a.id, repo.reminderAt(a))))
        assertEquals(3, shown().size)

        // B's and C's own alarms then do nothing more, and need no sync.
        assertFalse(actions.handle(ReminderReceiver.fireIntent(context, b.id, repo.reminderAt(b))))
        assertFalse(actions.handle(ReminderReceiver.fireIntent(context, c.id, repo.reminderAt(c))))
        assertEquals(3, shown().size)
        assertTrue(notifications.shownTaskIds().none { it == later.id })
    }

    @Test
    fun aTaskThatWasOverdueWhenAddedIsNotPostedWithOthers() = runBlocking {
        val a = repo.addTask(draft(title = "Take medicine", date = "2026-12-11", time = "10:05"))
        scheduler.sync()
        time.advanceMinutes(5)
        // Added after its time had passed: it never had an alarm, so it isn't reminded.
        val late = repo.addTask(draft(title = "Already late", date = "2026-12-11", time = "10:05"))

        actions.handle(ReminderReceiver.fireIntent(context, a.id, repo.reminderAt(a)))

        assertEquals(listOf(a.id), notifications.shownTaskIds())
        assertNull(notifications.shownTaskIds().firstOrNull { it == late.id })
    }

    @Test
    fun theSummaryShowsOnlyOnceADay() = runBlocking {
        repo.addTask(draft(title = "Pay internet bill", date = "2026-12-10", time = "09:00"))
        assertTrue(summaries.showOnce())
        notifications.cancelSummary()
        assertFalse(summaries.showOnce())
        assertTrue(shown().isEmpty())
        time.advanceDays(1)
        assertTrue(summaries.showOnce())
    }

    @Test
    fun afterARestartAMissedSummaryShowsOnce() = runBlocking {
        repo.addTask(draft(title = "Pay internet bill", date = "2026-12-10", time = "09:00"))
        // 10:00, the summary was due at 09:00 while the phone was off.
        assertTrue(summaries.catchUpAfterBoot())
        assertFalse(summaries.catchUpAfterBoot())
    }

    @Test
    fun anEmptySummaryIsNotShown() = runBlocking {
        assertFalse(summaries.catchUpAfterBoot())
        assertTrue(shown().isEmpty())
    }
}
