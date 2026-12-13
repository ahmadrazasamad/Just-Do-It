package com.justdoit.app.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.justdoit.app.AppLinks
import com.justdoit.app.R
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Once a day (WorkManager, also when the app isn't open): the automatic backup (skipped when
 * nothing changed or no folder is picked yet), then the monthly off-phone reminder check.
 */
class BackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun backupManager(): BackupManager
    }

    override suspend fun doWork(): Result {
        val manager = EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).backupManager()
        val outcome = manager.backUp()
        manager.remindOffPhoneIfDue()
        // A write that failed (e.g. storage full) is tried again later today; nothing to retry
        // for "unchanged", "no folder" or "folder lost" (Settings and the main screen say so).
        return if (outcome is BackupOutcome.Failed) Result.retry() else Result.success()
    }

    companion object {
        private const val WORK_NAME = "daily-backup"

        /** Schedules the daily run; an existing schedule is kept, so this is safe at every start. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<BackupWorker>(1, TimeUnit.DAYS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}

/** The monthly "Copy your backup off the phone" notification. */
@Singleton
class BackupNotifications @Inject constructor(@ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannel() {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Backup reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Once a month, a reminder to copy your backup off the phone"
            },
        )
    }

    fun showOffPhoneReminder() {
        if (!manager.areNotificationsEnabled()) return
        val open = PendingIntent.getActivity(
            context,
            REQUEST,
            AppLinks.shareBackup(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand_blue))
            .setContentTitle("Copy your backup off the phone")
            .setContentText("Tap to send the latest backup to Google Drive, email or your PC.")
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    "Your backups are on this phone, so they can't help if it's lost or broken. " +
                        "Tap to send the latest one to Google Drive, email or your PC.",
                ),
            )
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        try {
            manager.notify(TAG, ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelOffPhoneReminder() = manager.cancel(TAG, ID)

    private companion object {
        const val CHANNEL = "backup"
        const val TAG = "backup"
        const val ID = 1
        const val REQUEST = 7_001
    }
}
