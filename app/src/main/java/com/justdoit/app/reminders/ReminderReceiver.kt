package com.justdoit.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.CallSuper
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.speech.SpeechItem
import com.justdoit.app.speech.SpeechRequests
import com.justdoit.app.widget.WidgetRefresh
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Receives the reminder alarms and the notification buttons (the work is in [ReminderActions]):
 * - a task's alarm fired: show its notification (if the task still reminds at that moment), and
 *   any other reminder due at the same minute, then sync once;
 * - Done: complete the task (a repeating task gets its next occurrence);
 * - Snooze: remind again in 10 minutes;
 * - the daily summary alarm: one notification listing overdue tasks and the rest of today's.
 * Not exported: only the app's own alarms and notifications can send these.
 */
@AndroidEntryPoint
class ReminderReceiver : InjectedReceiver() {

    @Inject lateinit var actions: ReminderActions
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val pending = goAsync()
        scope.launch {
            var sync = true
            try {
                sync = actions.handle(intent)
            } catch (e: DataRuleException) {
                // The task was deleted or changed meanwhile: nothing to do.
                Log.w(TAG, "Skipped ${intent.action}: ${e.rule}")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Handling ${intent.action} failed", e)
            } finally {
                // Never let a failure here crash the app or skip finish().
                if (sync) logFailure("Sync") { scheduler.sync() }
                // A task's due time has come: the widget shows it as overdue now.
                if (intent.action == ACTION_FIRE) logFailure("Widget") { WidgetRefresh.clockTick(context) }
                pending.finish()
            }
        }
    }

    companion object {
        private const val TAG = "JustDoItReminders"
        const val ACTION_FIRE = "com.justdoit.app.action.REMINDER"
        const val ACTION_DONE = "com.justdoit.app.action.DONE"
        const val ACTION_SNOOZE = "com.justdoit.app.action.SNOOZE"
        const val ACTION_SUMMARY = "com.justdoit.app.action.OVERDUE_SUMMARY"
        internal const val EXTRA_TASK_ID = "com.justdoit.app.extra.TASK_ID"
        internal const val EXTRA_TRIGGER_AT = "com.justdoit.app.extra.TRIGGER_AT"

        fun intent(context: Context, action: String, taskId: Long): Intent =
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_TASK_ID, taskId)

        fun fireIntent(context: Context, taskId: Long, triggerAtMillis: Long): Intent =
            intent(context, ACTION_FIRE, taskId).putExtra(EXTRA_TRIGGER_AT, triggerAtMillis)

        fun summaryIntent(context: Context): Intent =
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_SUMMARY)
    }
}

/** What the reminder alarms and notification buttons do (the receiver only runs it). */
@Singleton
class ReminderActions @Inject constructor(
    private val repo: TaskRepository,
    private val scheduler: ReminderScheduler,
    private val notifications: ReminderNotifications,
    private val summaries: DailySummaryPoster,
    private val time: TimeSource,
    private val speech: SpeechRequests,
) {
    /** Handles [intent]; returns whether the alarms need a sync afterwards. */
    suspend fun handle(intent: Intent): Boolean {
        val taskId = intent.getLongExtra(ReminderReceiver.EXTRA_TASK_ID, -1L)
        when (intent.action) {
            ReminderReceiver.ACTION_FIRE -> return fire(taskId, intent.getLongExtra(ReminderReceiver.EXTRA_TRIGGER_AT, 0L))
            ReminderReceiver.ACTION_DONE -> {
                notifications.cancelTask(taskId)
                repo.completeTask(taskId)
            }
            ReminderReceiver.ACTION_SNOOZE -> {
                notifications.cancelTask(taskId)
                repo.snoozeTask(taskId, time.nowMillis() + TimeUnit.MINUTES.toMillis(ReminderNotifications.SNOOZE_MINUTES))
            }
            ReminderReceiver.ACTION_SUMMARY -> summaries.showOnce()
        }
        return true
    }

    /**
     * A task's alarm: shows its reminder, and every other reminder due at the same minute whose
     * alarm hasn't come yet, so they all appear together before the one sync. An alarm whose
     * reminder was already posted that way does nothing (and needs no sync).
     */
    private suspend fun fire(taskId: Long, fired: Long): Boolean {
        if (posted[taskId] == fired) return false
        val now = time.nowMillis()
        val task = repo.getTask(taskId)
        if (task != null && task.isActive && ReminderPlan.stillDue(repo.reminderAt(task), fired, now)) post(task, fired)
        for (other in repo.remindersDueBetween(now - ReminderPlan.SAME_MINUTE_MS, now)) {
            val at = repo.reminderAt(other)
            if (other.id != taskId && scheduler.hasAlarm(other.id) && posted[other.id] != at) post(other, at)
        }
        return true
    }

    private suspend fun post(task: TaskEntity, at: Long) {
        val old = time.nowMillis() - TimeUnit.MINUTES.toMillis(10)
        posted.entries.removeIf { it.value < old }
        posted[task.id] = at
        val listName = repo.getLists().firstOrNull { it.id == task.listId }?.name
        // "Read reminders aloud": spoken after the notification, if the rules allow.
        if (notifications.showTask(task, listName)) speech.request(SpeechItem.Task(task.id, time.nowMillis()))
    }

    /** Reminders posted lately (task id to reminder time), so a later alarm for one isn't posted twice. */
    private val posted = ConcurrentHashMap<Long, Long>()
}

/**
 * The daily summary: shown at most once a day (the day is recorded), and only when there's
 * something to list. Also spoken, if "Read reminders aloud" is on.
 */
@Singleton
class DailySummaryPoster @Inject constructor(
    private val repo: TaskRepository,
    private val settings: SettingsStore,
    private val notifications: ReminderNotifications,
    private val speech: SpeechRequests,
    private val time: TimeSource,
) {
    /** Shows today's summary unless it was already shown today. Returns whether it was shown. */
    suspend fun showOnce(): Boolean {
        val setting = settings.summaryNow()
        if (!setting.enabled) return false
        val today = time.today()
        if (settings.summaryShownOn() == today) return false
        val summary = repo.dailySummary()
        if (!notifications.showSummary(summary)) return false
        settings.setSummaryShownOn(today)
        speech.request(SpeechItem.Summary(time.nowMillis()))
        return true
    }

    /**
     * After the phone starts again: if today's summary time passed while it was off, shows it
     * once now (if there's anything to list). Task reminders missed meanwhile aren't shown: those
     * tasks already appear as overdue.
     */
    suspend fun catchUpAfterBoot(): Boolean {
        val setting = settings.summaryNow()
        if (!setting.enabled) return false
        if (!ReminderPlan.summaryMissedToday(time.nowMillis(), setting.time, time.zone(), settings.summaryShownOn())) return false
        return showOnce()
    }
}

/**
 * Reschedules every reminder after a reboot, a change of the clock, time zone or 12/24-hour
 * setting, an app update, or a change to the exact-alarm permission (alarms don't survive a
 * reboot). After a reboot, a daily summary missed while the phone was off is shown once.
 */
@AndroidEntryPoint
class SystemEventsReceiver : InjectedReceiver() {

    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var summaries: DailySummaryPoster
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action !in HANDLED) return
        val pending = goAsync()
        scope.launch {
            try {
                if (intent.action == Intent.ACTION_BOOT_COMPLETED) logFailure("Summary after boot") { summaries.catchUpAfterBoot() }
                logFailure("Sync") { scheduler.sync() }
                // The widget's dates may read differently now (overdue, 12/24 hours): redraw it,
                // even one that's already showing.
                logFailure("Widget") { WidgetRefresh.clockTick(context) }
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            // Also sent when the 12/24-hour setting changes.
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
    }
}

/** Runs [block]; an unexpected error is logged, never thrown (a receiver must always finish). */
internal suspend fun logFailure(what: String, block: suspend () -> Unit) {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("JustDoItReminders", "$what failed", e)
    }
}

/**
 * Base class for receivers that Hilt injects. Hilt injects in `onReceive` of a generated parent
 * class, reached through `super.onReceive`; Kotlin can't call the abstract original, so this
 * class gives it an empty body.
 */
abstract class InjectedReceiver : BroadcastReceiver() {
    @CallSuper
    override fun onReceive(context: Context, intent: Intent) = Unit
}
