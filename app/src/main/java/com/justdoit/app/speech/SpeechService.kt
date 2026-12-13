package com.justdoit.app.speech

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.justdoit.app.R
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.reminders.InjectedReceiver
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "JustDoItSpeech"

/**
 * Starts speech for a reminder or the summary. Called right after the notification is shown
 * (from the exact alarm, which lets the app start a brief foreground service).
 */
@Singleton
class SpeechRequests @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: SettingsStore,
    private val rechecks: SpeechRechecks,
) {
    suspend fun request(item: SpeechItem) {
        if (!settings.readAloudNow()) return
        start(item)
    }

    /** Starts the speaking service for [item]; if Android refuses, tries again from an alarm. */
    fun start(item: SpeechItem) {
        try {
            ContextCompat.startForegroundService(context, item.putInto(Intent(context, SpeechService::class.java)))
        } catch (e: Exception) {
            // E.g. Android doesn't allow starting it at this moment.
            Log.w(TAG, "Couldn't start speaking ${item.key}: ${e.javaClass.simpleName}")
            rechecks.schedule(item)
        }
    }
}

/**
 * Re-checks while other sound is playing: each one is its own short exact alarm, about every
 * [INTERVAL_MS], for up to [MAX_WAIT_MS] after the reminder. Nothing holds a receiver open while
 * waiting. After that, the speech is skipped (the notification stays) and logged, never retried.
 */
@Singleton
class SpeechRechecks @Inject constructor(
    @ApplicationContext private val context: Context,
    private val time: TimeSource,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun schedule(item: SpeechItem) {
        val at = time.nowMillis() + INTERVAL_MS
        if (at > item.firstAt + MAX_WAIT_MS) {
            Log.i(TAG, "Skipped ${item.key}: still not quiet after ${MAX_WAIT_MS / 60_000} minutes")
            return
        }
        val intent = PendingIntent.getBroadcast(
            context,
            REQUEST,
            item.putInto(Intent(context, SpeechRecheckReceiver::class.java)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    companion object {
        const val INTERVAL_MS = 30_000L
        val MAX_WAIT_MS = TimeUnit.MINUTES.toMillis(10)
        private const val REQUEST = 7_100
    }
}

/** A re-check alarm: speak now if it's quiet, wait again if not, or give up. */
@AndroidEntryPoint
class SpeechRecheckReceiver : InjectedReceiver() {
    @Inject lateinit var gate: SpeechGate
    @Inject lateinit var rechecks: SpeechRechecks
    @Inject lateinit var requests: SpeechRequests

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val item = SpeechItem.from(intent) ?: return
        when (val check = gate.check(item)) {
            SpeechCheck.Go -> requests.start(item)
            is SpeechCheck.Wait -> rechecks.schedule(item)
            is SpeechCheck.Skip -> Log.i(TAG, "Skipped ${item.key}: ${check.reason}")
        }
    }
}

/**
 * Speaks reminders one after another. A brief foreground service (started from the reminder's
 * exact alarm): it holds the queue, checks the rules before each item, speaks, and stops as soon
 * as the queue is empty.
 */
@AndroidEntryPoint
class SpeechService : Service() {
    @Inject lateinit var repo: TaskRepository
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var gate: SpeechGate
    @Inject lateinit var rechecks: SpeechRechecks
    @Inject lateinit var time: TimeSource

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queue = ArrayDeque<SpeechItem>()
    private var worker: Job? = null
    private var lastStartId = 0
    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        goForeground()
        SpeechItem.from(intent)?.let { item -> if (queue.none { it.key == item.key }) queue.addLast(item) }
        if (worker?.isActive != true) worker = scope.launch { work() }
        return START_NOT_STICKY
    }

    private suspend fun work() {
        while (queue.isNotEmpty()) {
            val item = queue.removeFirst()
            try {
                handle(item)
            } catch (e: Exception) {
                Log.w(TAG, "Speaking ${item.key} failed", e)
            }
        }
        // Main thread: no new start can slip in between the check above and stopping.
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(lastStartId)
    }

    private suspend fun handle(item: SpeechItem) {
        // The reminder's own notification sound plays as it appears: let it finish first.
        val waitUntil = System.currentTimeMillis() + OWN_SOUND_GRACE_MS
        var check = gate.check(item)
        while (check is SpeechCheck.Wait && System.currentTimeMillis() < waitUntil) {
            delay(500)
            check = gate.check(item)
        }
        when (check) {
            is SpeechCheck.Skip -> {
                Log.i(TAG, "Skipped ${item.key}: ${check.reason}")
                return
            }
            is SpeechCheck.Wait -> {
                Log.i(TAG, "Waiting to speak ${item.key}: ${check.reason}")
                rechecks.schedule(item)
                return
            }
            SpeechCheck.Go -> Unit
        }
        if (!settings.readAloudNow()) return
        val engine = engine()
        if (engine == null) {
            Log.w(TAG, "Skipped ${item.key}: no text-to-speech engine")
            return
        }
        val words = words(item, engine)
        if (words == null) {
            Log.i(TAG, "Skipped ${item.key}: nothing to say any more")
            return
        }
        speak(engine, words, item)
    }

    /** What to say, or null when the reminder no longer applies (done, deleted, snoozed again). */
    private suspend fun words(item: SpeechItem, engine: TextToSpeech): List<Utterance>? = when (item) {
        is SpeechItem.Task -> {
            val task = repo.getTask(item.taskId)
            if (task == null || !task.isActive || repo.reminderAt(task) > time.nowMillis()) {
                null
            } else {
                SpeechTexts.taskReminder(task.title, hasVoice(engine, SpeechTexts.URDU))
            }
        }
        is SpeechItem.Summary -> {
            val summary = repo.dailySummary()
            if (!settings.summaryNow().enabled || summary.isEmpty) {
                null
            } else {
                val line = Encouragements.pick(settings.lastEncouragement())
                settings.setLastEncouragement(line)
                SpeechTexts.summary(summary.overdue.size, summary.dueToday.size, Encouragements.LINES[line])
            }
        }
    }

    private suspend fun speak(engine: TextToSpeech, words: List<Utterance>, item: SpeechItem) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .build()
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            Log.i(TAG, "Skipped ${item.key}: Android refused the audio turn")
            return
        }
        try {
            engine.setAudioAttributes(attributes)
            val done = CompletableDeferred<Unit>()
            val lastId = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == lastId) done.complete(Unit)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    done.complete(Unit)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    Log.w(TAG, "Speech error $errorCode for ${item.key}")
                    done.complete(Unit)
                }
            })
            words.forEachIndexed { index, utterance ->
                engine.setLanguage(utterance.locale)
                val id = if (index == words.lastIndex) lastId else UUID.randomUUID().toString()
                engine.speak(utterance.text, TextToSpeech.QUEUE_ADD, null, id)
            }
            if (withTimeoutOrNull(SPEAK_TIMEOUT_MS) { done.await() } == null) {
                Log.w(TAG, "Speech for ${item.key} took too long; stopped")
                engine.stop()
            } else {
                Log.i(TAG, "Spoke ${item.key}")
            }
        } finally {
            audio.abandonAudioFocusRequest(focus)
        }
    }

    /** The text-to-speech engine, started once per run of the service (null if the phone has none). */
    private suspend fun engine(): TextToSpeech? {
        val ready = ttsReady ?: CompletableDeferred<Boolean>().also { deferred ->
            ttsReady = deferred
            tts = TextToSpeech(applicationContext) { status -> deferred.complete(status == TextToSpeech.SUCCESS) }
        }
        val ok = withTimeoutOrNull(ENGINE_TIMEOUT_MS) { ready.await() } == true
        return if (ok) tts else null
    }

    private fun goForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Reading reminders aloud", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown briefly while a reminder is read aloud"
            },
        )
        val notification: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(this, R.color.brand_blue))
            .setContentTitle("Reading a reminder aloud")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .build()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    /** Android ends a short foreground service after a few minutes: stop cleanly if that happens. */
    override fun onTimeout(startId: Int) {
        Log.w(TAG, "Speaking took too long; stopped")
        stopEverything()
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        onTimeout(startId)
    }

    private fun stopEverything() {
        queue.clear()
        worker?.cancel()
        tts?.stop()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        tts?.shutdown()
        tts = null
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "speaking"
        const val NOTIFICATION_ID = 7_200
        const val OWN_SOUND_GRACE_MS = 6_000L
        const val ENGINE_TIMEOUT_MS = 5_000L
        const val SPEAK_TIMEOUT_MS = 60_000L
    }
}

/** Whether the phone's text-to-speech engine has a voice for [locale]. */
fun hasVoice(engine: TextToSpeech, locale: java.util.Locale): Boolean =
    engine.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE
