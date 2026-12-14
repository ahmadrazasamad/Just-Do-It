package com.justdoit.app.reminders

import android.content.BroadcastReceiver
import androidx.annotation.CallSuper
import android.content.Context
import android.content.Intent
import android.util.Log
import com.justdoit.app.data.DataRuleException
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.speech.SpeechItem
import com.justdoit.app.widget.WidgetRefresh
import com.justdoit.app.speech.SpeechRequests
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit
import javax.inject.Inject

/**
 * Handles the reminder alarms and the notification buttons:
 * - a task's alarm fired: show its notification (if the task still reminds at that moment);
 * - Done: complete the task (a repeating task gets its next occurrence);
 * - Snooze: remind again in 10 minutes;
 * - the daily summary alarm: one notification listing overdue tasks and the rest of today's.
 * Not exported: only the app's own alarms and notifications can send these.
 */
@AndroidEntryPoint
class ReminderReceiver : InjectedReceiver() {

    @Inject lateinit var repo: TaskRepository
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var notifications: ReminderNotifications
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var time: TimeSource
    @Inject lateinit var speech: SpeechRequests
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val pending = goAsync()
        scope.launch {
            try {
                handle(intent)
            } catch (e: DataRuleException) {
                // The task was deleted or changed meanwhile: nothing to do.
                Log.w(TAG, "Skipped ${intent.action}: ${e.rule}")
            } finally {
                scheduler.sync()
                // A task's due time has come: the widget shows it as overdue now.
                if (intent.action == ACTION_FIRE) WidgetRefresh.clockTick(context)
                pending.finish()
            }
        }
    }

    private suspend fun handle(intent: Intent) {
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        when (intent.action) {
            ACTION_FIRE -> {
                val task = repo.getTask(taskId) ?: return
                if (!task.isActive) return
                val current = repo.reminderAt(task)
                val fired = intent.getLongExtra(EXTRA_TRIGGER_AT, 0L)
                if (ReminderPlan.stillDue(current, fired, time.nowMillis())) {
                    val listName = repo.getLists().firstOrNull { it.id == task.listId }?.name
                    // "Read reminders aloud": spoken after the notification, if the rules allow.
                    if (notifications.showTask(task, listName)) speech.request(SpeechItem.Task(task.id, time.nowMillis()))
                }
            }
            ACTION_DONE -> {
                notifications.cancelTask(taskId)
                repo.completeTask(taskId)
            }
            ACTION_SNOOZE -> {
                notifications.cancelTask(taskId)
                repo.snoozeTask(taskId, time.nowMillis() + TimeUnit.MINUTES.toMillis(ReminderNotifications.SNOOZE_MINUTES))
            }
            ACTION_SUMMARY -> {
                if (settings.summaryNow().enabled && notifications.showSummary(repo.dailySummary())) {
                    speech.request(SpeechItem.Summary(time.nowMillis()))
                }
            }
        }
    }

    companion object {
        private const val TAG = "JustDoItReminders"
        const val ACTION_FIRE = "com.justdoit.app.action.REMINDER"
        const val ACTION_DONE = "com.justdoit.app.action.DONE"
        const val ACTION_SNOOZE = "com.justdoit.app.action.SNOOZE"
        const val ACTION_SUMMARY = "com.justdoit.app.action.OVERDUE_SUMMARY"
        private const val EXTRA_TASK_ID = "com.justdoit.app.extra.TASK_ID"
        private const val EXTRA_TRIGGER_AT = "com.justdoit.app.extra.TRIGGER_AT"

        fun intent(context: Context, action: String, taskId: Long): Intent =
            Intent(context, ReminderReceiver::class.java).setAction(action).putExtra(EXTRA_TASK_ID, taskId)

        fun fireIntent(context: Context, taskId: Long, triggerAtMillis: Long): Intent =
            intent(context, ACTION_FIRE, taskId).putExtra(EXTRA_TRIGGER_AT, triggerAtMillis)

        fun summaryIntent(context: Context): Intent =
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_SUMMARY)
    }
}

/**
 * Reschedules every reminder after a reboot, a change of the clock or time zone, an app update,
 * or a change to the exact-alarm permission (alarms don't survive a reboot).
 */
@AndroidEntryPoint
class SystemEventsReceiver : InjectedReceiver() {

    @Inject lateinit var scheduler: ReminderScheduler
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action !in HANDLED) return
        val pending = goAsync()
        scope.launch {
            try {
                scheduler.sync()
                // The widget's dates ("Today", times in 12/24 hours) may read differently now.
                WidgetRefresh.now(context)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val HANDLED = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",
        )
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
