package com.justdoit.app.speech

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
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

    /** A unique address for this item (its speaking request, and the logs). */
    val key: Uri
        get() = when (this) {
            is Task -> Uri.parse("justdoit://speech/task/$taskId")
            is Summary -> Uri.parse("justdoit://speech/summary")
        }

    fun putInto(intent: Intent): Intent = intent.setData(key).putExtra(EXTRA_FIRST_AT, firstAt).also {
        if (this is Task) it.putExtra(EXTRA_TASK_ID, taskId)
    }

    /** One line for the stored waiting list: "task:12:1765440000000" or "summary:1765440000000". */
    fun encode(): String = when (this) {
        is Task -> "task:$taskId:$firstAt"
        is Summary -> "summary:$firstAt"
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

        /** The opposite of [encode]; null for anything else. */
        fun decode(text: String): SpeechItem? {
            val parts = text.split(':')
            return when {
                parts.size == 3 && parts[0] == "task" -> {
                    val id = parts[1].toLongOrNull() ?: return null
                    val at = parts[2].toLongOrNull() ?: return null
                    Task(id, at)
                }
                parts.size == 2 && parts[0] == "summary" -> parts[1].toLongOrNull()?.let { Summary(it) }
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

/** What the gate looks at, read from Android in one go (plain values, so the rules are testable). */
data class SpeechState(
    /** The app's notifications are allowed at all. */
    val notificationsOn: Boolean,
    /** The importance of this kind of notification's channel (null if it doesn't exist yet). */
    val channelImportance: Int?,
    /** The ringer is on "sound" (not silent or vibrate). */
    val ringerNormal: Boolean,
    val notificationVolume: Int,
    /** Do Not Disturb would block this notification. */
    val dndBlocks: Boolean,
    /** A phone or VoIP call is on. */
    val inCall: Boolean,
    /** How many players (any app, any kind: music, video, alarms, an Azan) are playing now; see [SpeechRules.playingNow]. */
    val othersPlaying: Int,
)

/** The rules for speaking, as one pure decision. */
object SpeechRules {
    fun decide(state: SpeechState): SpeechCheck = when {
        !state.notificationsOn -> SpeechCheck.Skip("notifications are off")
        state.channelImportance != null && state.channelImportance == NotificationManager.IMPORTANCE_NONE ->
            SpeechCheck.Skip("this kind of notification is off")
        // "Silent" (or lower) in Android's notification settings: the notification makes no
        // sound, so it isn't spoken either.
        state.channelImportance != null && state.channelImportance <= NotificationManager.IMPORTANCE_LOW ->
            SpeechCheck.Skip("this kind of notification is set to Silent")
        !state.ringerNormal -> SpeechCheck.Skip("phone on silent or vibrate")
        state.notificationVolume == 0 -> SpeechCheck.Skip("notification volume is 0")
        state.dndBlocks -> SpeechCheck.Skip("Do Not Disturb")
        // A call: wait, and speak once it has ended (within the 10 minutes).
        state.inCall -> SpeechCheck.Wait("a call is on")
        state.othersPlaying > 0 -> SpeechCheck.Wait("other sound is playing (${state.othersPlaying})")
        else -> SpeechCheck.Go
    }

    /** The kinds of sound that play on the music stream (music, video, games, the assistant, navigation). */
    private val MUSIC_STREAM_USAGES = setOf(
        AudioAttributes.USAGE_UNKNOWN,
        AudioAttributes.USAGE_MEDIA,
        AudioAttributes.USAGE_GAME,
        AudioAttributes.USAGE_ASSISTANT,
        AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE,
    )

    /**
     * How many of the listed players are really making sound. A music or video app that is
     * paused can keep its player in Android's list, so a music-stream player counts only while
     * the music stream is actually playing ([musicActive]). Every other kind (an alarm such as an
     * Azan, a call, another app's notification sound) counts whenever it's listed.
     */
    fun playingNow(usages: List<Int>, musicActive: Boolean): Int =
        usages.count { it !in MUSIC_STREAM_USAGES || musicActive }
}

/**
 * The rules for speaking: never over another app's sound (alarms included, e.g. an Azan app),
 * never on silent or vibrate, never when Do Not Disturb would block the notification, and only
 * while the app's notifications (and this kind of notification) are on and not Silent.
 */
@Singleton
class SpeechGate @Inject constructor(
    @ApplicationContext private val context: Context,
    private val notifications: ReminderNotifications,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val system = context.getSystemService(NotificationManager::class.java)

    fun check(item: SpeechItem): SpeechCheck = SpeechRules.decide(state(item))

    fun state(item: SpeechItem): SpeechState {
        val channel = if (item is SpeechItem.Task) ReminderNotifications.CHANNEL_REMINDERS else ReminderNotifications.CHANNEL_SUMMARY
        val channelInfo = system.getNotificationChannel(channel)
        return SpeechState(
            notificationsOn = notifications.enabled(),
            channelImportance = channelInfo?.importance,
            ringerNormal = audio.ringerMode == AudioManager.RINGER_MODE_NORMAL,
            notificationVolume = audio.getStreamVolume(AudioManager.STREAM_NOTIFICATION),
            dndBlocks = dndBlocks(item, channelInfo?.canBypassDnd() == true),
            inCall = audio.mode != AudioManager.MODE_NORMAL,
            // Everything playing right now, from any app and of any kind (music, alarms, Azan…),
            // leaving out a paused music or video player.
            othersPlaying = SpeechRules.playingNow(
                usages = audio.activePlaybackConfigurations.map { it.audioAttributes.usage },
                musicActive = audio.isMusicActive,
            ),
        )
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
