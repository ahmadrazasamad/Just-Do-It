package com.justdoit.app.speech

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import com.justdoit.app.reminders.ReminderNotifications
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/** Something to say: a task's reminder or the daily summary. [firstAt] = when it was first due. */
sealed interface SpeechItem {
    val firstAt: Long

    data class Task(val taskId: Long, override val firstAt: Long) : SpeechItem
    data class Summary(override val firstAt: Long) : SpeechItem

    /** A unique address for this item's re-check alarm. */
    val key: Uri
        get() = when (this) {
            is Task -> Uri.parse("justdoit://speech/task/$taskId")
            is Summary -> Uri.parse("justdoit://speech/summary")
        }

    fun putInto(intent: Intent): Intent = intent.setData(key).putExtra(EXTRA_FIRST_AT, firstAt).also {
        if (this is Task) it.putExtra(EXTRA_TASK_ID, taskId)
    }

    companion object {
        private const val EXTRA_TASK_ID = "com.justdoit.app.extra.SPEECH_TASK_ID"
        private const val EXTRA_FIRST_AT = "com.justdoit.app.extra.SPEECH_FIRST_AT"

        fun from(intent: Intent?): SpeechItem? {
            intent ?: return null
            val firstAt = intent.getLongExtra(EXTRA_FIRST_AT, 0L)
            return when (intent.data?.pathSegments?.firstOrNull()) {
                "task" -> intent.getLongExtra(EXTRA_TASK_ID, -1L).takeIf { it >= 0 }?.let { Task(it, firstAt) }
                "summary" -> Summary(firstAt)
                else -> null
            }
        }
    }
}

/** Whether the app may speak right now. */
sealed interface SpeechCheck {
    data object Go : SpeechCheck

    /** Another app is playing sound (or a call is on): wait and check again. */
    data class Wait(val reason: String) : SpeechCheck

    /** Not now and not later: silent, vibrate, Do Not Disturb, notifications off… */
    data class Skip(val reason: String) : SpeechCheck
}

/**
 * The rules for speaking: never over another app's sound (alarms included, e.g. an Azan app),
 * never on silent or vibrate, never when Do Not Disturb would block the notification, and only
 * while the app's notifications are on.
 */
@Singleton
class SpeechGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifications: ReminderNotifications,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val system = context.getSystemService(NotificationManager::class.java)

    fun check(item: SpeechItem): SpeechCheck {
        if (!notifications.enabled()) return SpeechCheck.Skip("notifications are off")
        val channel = if (item is SpeechItem.Task) ReminderNotifications.CHANNEL_REMINDERS else ReminderNotifications.CHANNEL_SUMMARY
        val channelInfo = system.getNotificationChannel(channel)
        if (channelInfo != null && channelInfo.importance == NotificationManager.IMPORTANCE_NONE) {
            return SpeechCheck.Skip("this kind of notification is off")
        }
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return SpeechCheck.Skip("phone on silent or vibrate")
        if (audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION) == 0) return SpeechCheck.Skip("notification volume is 0")
        if (dndBlocks(item, channelInfo?.canBypassDnd() == true)) return SpeechCheck.Skip("Do Not Disturb")
        if (audio.mode != AudioManager.MODE_NORMAL) return SpeechCheck.Wait("a call is on")
        // Everything playing right now, from any app and of any kind (music, alarms, Azan…).
        val playing = audio.activePlaybackConfigurations
        if (playing.isNotEmpty()) return SpeechCheck.Wait("other sound is playing (${playing.size})")
        return SpeechCheck.Go
    }

    private fun dndBlocks(item: SpeechItem, channelBypasses: Boolean): Boolean =
        when (system.currentInterruptionFilter) {
            NotificationManager.INTERRUPTION_FILTER_ALL, NotificationManager.INTERRUPTION_FILTER_UNKNOWN -> false
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> {
                // Reminders get through if the user allows reminders in Do Not Disturb.
                val remindersAllowed = item is SpeechItem.Task &&
                    (system.notificationPolicy.priorityCategories and NotificationManager.Policy.PRIORITY_CATEGORY_REMINDERS) != 0
                !(remindersAllowed || channelBypasses)
            }
            else -> true // Alarms only, or total silence.
        }
}
