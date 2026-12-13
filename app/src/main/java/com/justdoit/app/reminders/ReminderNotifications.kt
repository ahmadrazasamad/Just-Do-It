package com.justdoit.app.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.justdoit.app.AppLinks
import com.justdoit.app.R
import com.justdoit.app.data.DailySummary
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.DueFormat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.time.LocalDate
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Builds and posts the app's notifications: one per task reminder, and the daily summary. */
@Singleton
class ReminderNotifications @Inject constructor(@ApplicationContext private val context: Context) {

    private val manager = NotificationManagerCompat.from(context)

    /** Notifications are allowed (permission on Android 13+, and not switched off in system settings). */
    fun enabled(): Boolean {
        val permission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return permission && manager.areNotificationsEnabled()
    }

    fun createChannels() {
        val system = context.getSystemService(NotificationManager::class.java)
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_REMINDERS, "Task reminders", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A notification at each task's due time"
            },
        )
        system.createNotificationChannel(
            NotificationChannel(CHANNEL_SUMMARY, "Daily summary", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Once a day, what's due today and anything overdue"
            },
        )
    }

    /** The reminder for one task, with Done and Snooze. Returns whether it was shown. */
    fun showTask(task: TaskEntity, listName: String?): Boolean {
        if (!enabled()) return false
        val format = DueFormat(DateFormat.is24HourFormat(context), Locale.getDefault())
        val today = LocalDate.now()
        val due = if (task.dueDate == today) format.time(task.dueTime) else "${format.date(task.dueDate, today)}, ${format.time(task.dueTime)}"
        val text = listOfNotNull("Due $due", listName).joinToString(" · ")
        val id = notificationId(task.id)
        val notification = NotificationCompat.Builder(context, CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand_blue))
            .setContentTitle(task.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(listOfNotNull(text, task.note).joinToString("\n")))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .addExtras(android.os.Bundle().apply { putLong(EXTRA_TASK_ID, task.id) })
            .setContentIntent(activityIntent(id, AppLinks.openTask(context, task.id)))
            .addAction(0, "Done", receiverIntent(ReminderReceiver.ACTION_DONE, task.id))
            .addAction(0, "Snooze ${SNOOZE_MINUTES} min", receiverIntent(ReminderReceiver.ACTION_SNOOZE, task.id))
            .build()
        return post(TAG_TASK, id, notification)
    }

    fun cancelTask(taskId: Long) = manager.cancel(TAG_TASK, notificationId(taskId))

    /**
     * One notification listing the overdue tasks, then the rest of today's; removed when there's
     * nothing overdue and nothing due today.
     */
    fun showSummary(summary: DailySummary): Boolean {
        if (summary.isEmpty) {
            cancelSummary()
            return false
        }
        if (!enabled()) return false
        val format = DueFormat(DateFormat.is24HourFormat(context), Locale.getDefault())
        val tasks = summary.overdue + summary.dueToday
        val titles = tasks.map { it.title }
        val lines = summary.overdue.map { "${it.title} · overdue" } +
            summary.dueToday.map { "${it.title} · ${format.time(it.dueTime)}" }
        val title = ReminderPlan.summaryTitle(summary.overdue.size, summary.dueToday.size)
        val inbox = NotificationCompat.InboxStyle().setBigContentTitle(title)
        lines.take(6).forEach { inbox.addLine(it) }
        if (lines.size > 6) inbox.setSummaryText("+${lines.size - 6} more")
        val notification = NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand_coral))
            .setContentTitle(title)
            .setContentText(ReminderPlan.summaryText(titles))
            .setStyle(inbox)
            .setNumber(titles.size)
            .setAutoCancel(true)
            .setContentIntent(activityIntent(SUMMARY_ID, AppLinks.overdue(context)))
            .build()
        return post(TAG_SUMMARY, SUMMARY_ID, notification)
    }

    fun cancelSummary() = manager.cancel(TAG_SUMMARY, SUMMARY_ID)

    /** Task ids whose reminder notification is showing right now. */
    fun shownTaskIds(): List<Long> =
        context.getSystemService(NotificationManager::class.java).activeNotifications
            .filter { it.tag == TAG_TASK }
            .mapNotNull { it.notification.extras.getLong(EXTRA_TASK_ID, -1L).takeIf { id -> id >= 0 } }

    private fun post(tag: String, id: Int, notification: android.app.Notification): Boolean {
        // enabled() checked the permission; the call can still fail if it's revoked this instant.
        return try {
            manager.notify(tag, id, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    private fun activityIntent(requestCode: Int, intent: Intent): PendingIntent =
        PendingIntent.getActivity(context, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun receiverIntent(action: String, taskId: Long): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            notificationId(taskId),
            ReminderReceiver.intent(context, action, taskId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        const val CHANNEL_REMINDERS = "reminders"
        const val CHANNEL_SUMMARY = "overdue_summary"
        const val SNOOZE_MINUTES = 10L
        private const val TAG_TASK = "task"
        private const val TAG_SUMMARY = "summary"
        private const val SUMMARY_ID = 1
        private const val EXTRA_TASK_ID = "com.justdoit.app.extra.NOTIFIED_TASK_ID"

        /** Task ids are database row ids; they fit an Int for any realistic number of tasks. */
        fun notificationId(taskId: Long): Int = (taskId % Int.MAX_VALUE).toInt()
    }
}
