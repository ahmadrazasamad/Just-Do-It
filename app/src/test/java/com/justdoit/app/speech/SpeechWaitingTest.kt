package com.justdoit.app.speech

import android.app.AlarmManager
import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.db.FakeTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/**
 * Reminders waiting to be spoken: one shared re-check alarm, stored, and the 10-minute cap.
 *
 * Runs on a plain Application, not the app's own: the app's start-up work drops waiting items
 * whose task doesn't exist (tasks 1 and 2 here don't), and when it ran mid-test it cancelled
 * the alarm a test was checking (QA-015).
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class SpeechWaitingTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val alarms get() = shadowOf(context.getSystemService(AlarmManager::class.java))
    private val time = FakeTime()
    private lateinit var waiting: SpeechWaiting

    /** Alarms aimed at the re-check receiver. */
    private fun recheckAlarms() = alarms.scheduledAlarms.filter {
        shadowOf(it.operation).savedIntent.component?.className == SpeechRecheckReceiver::class.java.name
    }

    @Before
    fun setUp() {
        // Every test starts with nothing stored and no alarm set.
        context.getSharedPreferences("speech_waiting", Context.MODE_PRIVATE).edit().clear().commit()
        val manager = context.getSystemService(AlarmManager::class.java)
        alarms.scheduledAlarms.forEach { alarm -> alarm.operation?.let(manager::cancel) }
        assertTrue(alarms.scheduledAlarms.isEmpty())
        waiting = SpeechWaiting(context, time)
    }

    @Test
    fun `everything waiting shares one re-check alarm`() {
        val now = time.nowMillis()
        assertTrue(waiting.add(SpeechItem.Task(1, now)))
        assertTrue(waiting.add(SpeechItem.Task(2, now)))
        assertTrue(waiting.add(SpeechItem.Summary(now)))

        assertEquals(3, waiting.items().size)
        assertEquals(1, recheckAlarms().size)
        assertEquals(now + SpeechWaitPlan.INTERVAL_MS, recheckAlarms().single().triggerAtMs)
    }

    @Test
    fun `an alarm already due soon isn't pushed back by a newer item`() {
        val start = time.nowMillis()
        waiting.add(SpeechItem.Task(1, start))
        time.now += 20_000
        waiting.add(SpeechItem.Task(2, time.nowMillis()))
        assertEquals(1, recheckAlarms().size)
        assertEquals(start + SpeechWaitPlan.INTERVAL_MS, recheckAlarms().single().triggerAtMs)
    }

    @Test
    fun `the same reminder waits only once`() {
        val now = time.nowMillis()
        waiting.add(SpeechItem.Task(1, now))
        waiting.add(SpeechItem.Task(1, now))
        assertEquals(listOf(SpeechItem.Task(1, now)), waiting.items())
    }

    @Test
    fun `waiting items survive the process ending`() {
        val now = time.nowMillis()
        waiting.add(SpeechItem.Task(7, now))
        waiting.add(SpeechItem.Summary(now))
        val afterRestart = SpeechWaiting(context, time)
        assertEquals(setOf(SpeechItem.Task(7, now), SpeechItem.Summary(now)), afterRestart.items().toSet())
    }

    @Test
    fun `after 10 minutes it stops waiting`() {
        val firstAt = time.nowMillis()
        time.now += TimeUnit.MINUTES.toMillis(9) + 31_000 // the next re-check would be past 10 minutes
        assertFalse(waiting.add(SpeechItem.Task(3, firstAt)))
        assertTrue(waiting.items().isEmpty())
        assertTrue(recheckAlarms().isEmpty())
    }

    @Test
    fun `the 10-minute cap counts from when the reminder first fired`() {
        val firstAt = 1_000_000L
        assertTrue(SpeechWaitPlan.mayWait(SpeechItem.Task(1, firstAt), firstAt))
        assertTrue(SpeechWaitPlan.mayWait(SpeechItem.Task(1, firstAt), firstAt + TimeUnit.MINUTES.toMillis(9) + 30_000))
        assertFalse(SpeechWaitPlan.mayWait(SpeechItem.Task(1, firstAt), firstAt + TimeUnit.MINUTES.toMillis(9) + 30_001))
    }

    @Test
    fun `taking everything empties the list, and clearing cancels the alarm`() {
        val now = time.nowMillis()
        waiting.add(SpeechItem.Task(1, now))
        waiting.add(SpeechItem.Task(2, now))
        assertEquals(2, waiting.takeAll().size)
        assertTrue(waiting.items().isEmpty())

        waiting.add(SpeechItem.Task(1, now))
        waiting.remove(listOf(SpeechItem.Task(1, now)))
        assertTrue(waiting.items().isEmpty())
        assertTrue(recheckAlarms().isEmpty())
    }

    @Test
    fun `items are stored and read back exactly`() {
        for (item in listOf(SpeechItem.Task(42, 1_765_440_000_000), SpeechItem.Summary(5))) {
            assertEquals(item, SpeechItem.decode(item.encode()))
        }
        assertEquals(null, SpeechItem.decode("task:x:1"))
        assertEquals(null, SpeechItem.decode("nonsense"))
    }
}
