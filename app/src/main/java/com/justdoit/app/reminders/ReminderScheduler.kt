package com.justdoit.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.util.Log
import com.justdoit.app.data.DailySummary
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.settings.SettingsStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps Android's alarms in step with the tasks: one exact alarm per upcoming reminder (the
 * soonest [ReminderPlan.MAX_ALARMS]), plus one for the daily summary.
 *
 * [sync] is safe to call any number of times: after every change to the tasks, after a reboot,
 * a time or time-zone change, an app update, and whenever an alarm fires. It only reads tasks,
 * so it never changes `updated_at`.
 */
@Singleton
class ReminderScheduler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: TaskRepository,
    private val settings: SettingsStore,
    private val notifications: ReminderNotifications,
    private val time: TimeSource,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    suspend fun sync() = mutex.withLock {
        val now = time.nowMillis()
        // One read of the active tasks, for the reminders, the notifications and the summary.
        val active = repo.activeTasks()
        val slots = repo.remindersFrom(active)
        val wanted = ReminderPlan.alarmsToSet(slots, now)
        val wantedIds = wanted.map { it.taskId }.toSet()

        // Alarms set last time for tasks that no longer need one (completed, deleted, moved to
        // the past, or pushed out of the soonest set).
        val previous = prefs.getStringSet(KEY_TASK_IDS, emptySet()).orEmpty().mapNotNull(String::toLongOrNull)
        previous.filter { it !in wantedIds }.forEach(::cancelTaskAlarm)
        wanted.forEach { setExact(it.triggerAtMillis, taskAlarm(it.taskId, it.triggerAtMillis)) }
        prefs.edit().putStringSet(KEY_TASK_IDS, wantedIds.map(Long::toString).toSet()).apply()

        tidyNotifications(active.mapTo(HashSet()) { it.id }, slots.associate { it.taskId to it.triggerAtMillis }, now)
        scheduleSummary(now, repo.dailySummaryFrom(active))
        Log.d(TAG, "Synced: ${wanted.size} task alarms (of ${slots.size} upcoming reminders)")
    }

    /**
     * Removes reminder notifications that no longer apply: the task was completed or deleted,
     * or was moved to a later time (it will remind again then).
     */
    private fun tidyNotifications(activeIds: Set<Long>, upcoming: Map<Long, Long>, now: Long) {
        for (id in notifications.shownTaskIds()) {
            val later = upcoming[id]?.let { it > now } == true
            if (id !in activeIds || later) notifications.cancelTask(id)
        }
    }

    private suspend fun scheduleSummary(now: Long, today: DailySummary) {
        val summary = settings.summaryNow()
        val intent = summaryAlarm()
        if (summary.enabled) {
            setExact(ReminderPlan.nextSummary(now, summary.time, time.zone(), settings.summaryShownOn()), intent)
        } else {
            alarms.cancel(intent)
            notifications.cancelSummary()
        }
        // An old summary goes away once nothing is overdue or due today any more.
        if (today.isEmpty) notifications.cancelSummary()
    }

    /** Whether a reminder alarm is set for [taskId] (it's among the soonest reminders). */
    fun hasAlarm(taskId: Long): Boolean =
        prefs.getStringSet(KEY_TASK_IDS, emptySet()).orEmpty().contains(taskId.toString())

    private fun setExact(atMillis: Long, intent: PendingIntent) {
        // USE_EXACT_ALARM (Android 13+) is granted with the app; Android 12 asks for
        // SCHEDULE_EXACT_ALARM, which the user can refuse: then a slightly inexact alarm.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, intent)
        }
    }

    private fun cancelTaskAlarm(taskId: Long) {
        alarms.cancel(taskAlarm(taskId, 0L))
    }

    private fun taskAlarm(taskId: Long, triggerAtMillis: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            ReminderNotifications.notificationId(taskId),
            ReminderReceiver.fireIntent(context, taskId, triggerAtMillis),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun summaryAlarm(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            SUMMARY_REQUEST,
            ReminderReceiver.summaryIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private companion object {
        const val TAG = "JustDoItReminders"
        const val PREFS = "reminder_alarms"
        const val KEY_TASK_IDS = "task_ids"
        const val SUMMARY_REQUEST = -1
    }
}
