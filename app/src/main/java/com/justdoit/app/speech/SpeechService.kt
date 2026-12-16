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
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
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
import com.justdoit.app.reminders.ApplicationScope
import com.justdoit.app.reminders.InjectedReceiver
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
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
    private val waiting: SpeechWaiting,
    private val wakeLock: SpeechWakeLock,
) {
    suspend fun request(item: SpeechItem) {
        if (!settings.readAloudNow()) return
        start(item)
    }

    /** Starts the speaking service for [item]; if Android refuses, it waits for the next re-check. */
    fun start(item: SpeechItem) {
        // Keeps a sleeping phone awake from the alarm until the speech is done or skipped.
        wakeLock.acquire()
        try {
            ContextCompat.startForegroundService(context, item.putInto(Intent(context, SpeechService::class.java)))
        } catch (e: Exception) {
            // E.g. Android doesn't allow starting it at this moment.
            Log.w(TAG, "Couldn't start speaking ${item.key}: ${e.javaClass.simpleName}")
            waiting.add(item)
            if (!SpeechService.running) wakeLock.release()
        }
    }
}

/** The pure timing rules for waiting: re-check about every 30 seconds, for up to 10 minutes. */
object SpeechWaitPlan {
    const val INTERVAL_MS = 30_000L
    val MAX_WAIT_MS: Long = TimeUnit.MINUTES.toMillis(10)

    /** Whether [item] may wait for another re-check at [nowMillis] (the next one is still within the 10 minutes). */
    fun mayWait(item: SpeechItem, nowMillis: Long): Boolean = nowMillis + INTERVAL_MS <= item.firstAt + MAX_WAIT_MS

    /** When the shared alarm should go off: keep an alarm already due within the interval, else set a new one. */
    fun nextCheck(pendingAt: Long?, nowMillis: Long): Long =
        if (pendingAt != null && pendingAt > nowMillis && pendingAt <= nowMillis + INTERVAL_MS) pendingAt else nowMillis + INTERVAL_MS
}

/**
 * Everything waiting to be spoken (other sound playing, a call, Android refusing the audio
 * turn), stored so it survives the app's process ending, with **one** shared exact re-check
 * alarm for all of it, never one per reminder (so a long Azan can't use up Android's alarm
 * allowance and delay task reminders). After 10 minutes an item is skipped (the notification
 * stays) and logged, never retried.
 */
@Singleton
class SpeechWaiting @Inject constructor(
    @ApplicationContext private val context: Context,
    private val time: TimeSource,
) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Adds [item] (replacing the same reminder's older entry). Returns false when its 10 minutes are up. */
    @Synchronized
    fun add(item: SpeechItem): Boolean {
        val now = time.nowMillis()
        if (!SpeechWaitPlan.mayWait(item, now)) {
            Log.i(TAG, "Skipped ${item.key}: still not quiet after ${SpeechWaitPlan.MAX_WAIT_MS / 60_000} minutes")
            return false
        }
        val others = items().filter { it.key != item.key }
        save(others + item)
        scheduleCheck(now)
        return true
    }

    /** What's waiting now. */
    @Synchronized
    fun items(): List<SpeechItem> = prefs.getStringSet(KEY_ITEMS, emptySet()).orEmpty().mapNotNull(SpeechItem::decode)

    /** Takes everything out, for a re-check (whatever must wait longer is added back). */
    @Synchronized
    fun takeAll(): List<SpeechItem> {
        val all = items()
        prefs.edit().remove(KEY_ITEMS).remove(KEY_ALARM_AT).apply()
        return all
    }

    /** Drops [gone]; with nothing left, the shared alarm is cancelled too. */
    @Synchronized
    fun remove(gone: Collection<SpeechItem>) {
        if (gone.isEmpty()) return
        val keys = gone.map { it.key }.toSet()
        val left = items().filter { it.key !in keys }
        if (left.isEmpty()) clear() else save(left)
    }

    /** Drops everything (e.g. read aloud switched off) and cancels the shared alarm. */
    @Synchronized
    fun clear() {
        prefs.edit().remove(KEY_ITEMS).remove(KEY_ALARM_AT).apply()
        alarms.cancel(alarmIntent())
    }

    private fun save(items: List<SpeechItem>) {
        prefs.edit().putStringSet(KEY_ITEMS, items.map { it.encode() }.toSet()).apply()
    }

    private fun scheduleCheck(now: Long) {
        val pending = prefs.getLong(KEY_ALARM_AT, 0L).takeIf { it > 0 }
        val at = SpeechWaitPlan.nextCheck(pending, now)
        if (at == pending) return
        prefs.edit().putLong(KEY_ALARM_AT, at).apply()
        val intent = alarmIntent()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    private fun alarmIntent(): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST,
            Intent(context, SpeechRecheckReceiver::class.java).setData(Uri.parse("justdoit://speech/recheck")),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private companion object {
        const val PREFS = "speech_waiting"
        const val KEY_ITEMS = "items"
        const val KEY_ALARM_AT = "alarm_at"
        const val REQUEST = 7_100
    }
}

/** What to say for an item, and whether it still needs saying. */
@Singleton
class SpeechContent @Inject constructor(
    private val repo: TaskRepository,
    private val settings: SettingsStore,
    private val time: TimeSource,
) {
    /**
     * Whether [item] still needs speaking: read aloud is on, and the task still reminds now (not
     * done, deleted or snoozed) or the summary still has something to say.
     */
    suspend fun applies(item: SpeechItem): Boolean {
        if (!settings.readAloudNow()) return false
        return when (item) {
            is SpeechItem.Task -> {
                val task = repo.getTask(item.taskId)
                task != null && task.isActive && repo.reminderAt(task) <= time.nowMillis()
            }
            is SpeechItem.Summary -> settings.summaryNow().enabled && !repo.dailySummary().isEmpty
        }
    }

    /** What to say, or null when [item] no longer applies. */
    suspend fun words(item: SpeechItem): String? {
        if (!applies(item)) return null
        return when (item) {
            is SpeechItem.Task -> repo.getTask(item.taskId)?.let { SpeechTexts.taskReminder(it.title) }
            is SpeechItem.Summary -> {
                val summary = repo.dailySummary()
                val line = Encouragements.pick(settings.lastEncouragement())
                settings.setLastEncouragement(line)
                SpeechTexts.summary(summary.overdue.size, summary.dueToday.size, Encouragements.LINES[line])
            }
        }
    }
}

/**
 * The shared re-check: drops what no longer applies (quietly: no "Reading a reminder aloud"
 * flash for it), starts speaking what may be spoken now, and keeps the rest waiting.
 */
@Singleton
class SpeechRechecker @Inject constructor(
    private val waiting: SpeechWaiting,
    private val gate: SpeechGate,
    private val content: SpeechContent,
    private val requests: SpeechRequests,
) {
    suspend fun recheck() {
        for (item in waiting.takeAll()) {
            if (!content.applies(item)) {
                Log.i(TAG, "Dropped ${item.key}: it no longer applies")
                continue
            }
            when (val check = gate.check(item)) {
                SpeechCheck.Go -> requests.start(item)
                is SpeechCheck.Wait -> if (waiting.add(item)) Log.i(TAG, "Still waiting to speak ${item.key}: ${check.reason}")
                is SpeechCheck.Skip -> Log.i(TAG, "Skipped ${item.key}: ${check.reason}")
            }
        }
    }

    /** Drops waiting items that no longer apply (task done, deleted or snoozed; read aloud off). */
    suspend fun prune() {
        val items = waiting.items()
        if (items.isEmpty()) return
        waiting.remove(items.filter { !content.applies(it) })
    }
}

/** The shared re-check alarm. */
@AndroidEntryPoint
class SpeechRecheckReceiver : InjectedReceiver() {
    @Inject lateinit var rechecker: SpeechRechecker
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val pending = goAsync()
        scope.launch {
            try {
                rechecker.recheck()
            } catch (e: Exception) {
                Log.w(TAG, "Re-check failed", e)
            } finally {
                pending.finish()
            }
        }
    }
}

/** Holds the phone awake from a reminder's alarm until its speech is done or skipped (3 minutes at most). */
@Singleton
class SpeechWakeLock @Inject constructor(@ApplicationContext context: Context) {
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "JustDoIt:speech")
        .apply { setReferenceCounted(false) }

    fun acquire() = lock.acquire(HARD_LIMIT_MS)

    fun release() {
        if (lock.isHeld) lock.release()
    }

    private companion object {
        val HARD_LIMIT_MS: Long = TimeUnit.MINUTES.toMillis(3)
    }
}

/**
 * Speaks reminders one after another. A brief foreground service (started from the reminder's
 * exact alarm or the shared re-check alarm): it holds the queue, checks the rules before each
 * item, speaks, and stops as soon as the queue is empty.
 */
@AndroidEntryPoint
class SpeechService : Service() {
    @Inject lateinit var gate: SpeechGate
    @Inject lateinit var waiting: SpeechWaiting
    @Inject lateinit var content: SpeechContent
    @Inject lateinit var wakeLock: SpeechWakeLock

    // Main, not Main.immediate: the work starts after onStartCommand has returned, so the
    // service already counts as in the foreground when it asks for audio focus.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val queue = ArrayDeque<SpeechItem>()
    private var worker: Job? = null
    private var lastStartId = 0
    private var tts: TextToSpeech? = null
    private var ttsReady: CompletableDeferred<Boolean>? = null
    private val audio by lazy { getSystemService(AudioManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastStartId = startId
        goForeground()
        wakeLock.acquire()
        SpeechItem.from(intent)?.let { item -> if (queue.none { it.key == item.key }) queue.addLast(item) }
        if (worker?.isActive != true) worker = scope.launch { work() }
        return START_NOT_STICKY
    }

    private suspend fun work() {
        while (queue.isNotEmpty()) {
            val item = queue.removeFirst()
            try {
                handle(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Speaking ${item.key} failed", e)
            }
        }
        // Main thread: no new start can slip in between the check above and stopping.
        wakeLock.release()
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
                wait(item, check.reason)
                return
            }
            SpeechCheck.Go -> Unit
        }
        val words = content.words(item)
        if (words == null) {
            Log.i(TAG, "Dropped ${item.key}: it no longer applies")
            return
        }
        val engine = engine()
        if (engine == null) {
            Log.w(TAG, "Skipped ${item.key}: no text-to-speech engine")
            return
        }
        if (!speak(engine, words, item)) wait(item, "Android refused the audio turn")
    }

    /** Waits for the shared re-check (within the 10 minutes; after that it's skipped and logged). */
    private fun wait(item: SpeechItem, reason: String) {
        if (waiting.add(item)) Log.i(TAG, "Waiting to speak ${item.key}: $reason")
    }

    /** Speaks [words]. Returns false only when Android refused the audio turn (so it waits and tries again). */
    private suspend fun speak(engine: TextToSpeech, words: String, item: SpeechItem): Boolean {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .build()
        // Android may refuse for a moment right after the service starts: ask a few times.
        var granted = false
        for (attempt in 1..FOCUS_TRIES) {
            if (audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                granted = true
                break
            }
            if (attempt < FOCUS_TRIES) delay(FOCUS_RETRY_MS)
        }
        if (!granted) return false
        try {
            engine.setAudioAttributes(attributes)
            engine.setLanguage(SpeechTexts.ENGLISH)
            val result = CompletableDeferred<Int?>() // null = spoken; else the error code
            val id = UUID.randomUUID().toString()
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    if (utteranceId == id) result.complete(null)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    result.complete(TextToSpeech.ERROR)
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    result.complete(errorCode)
                }
            })
            if (engine.speak(words, TextToSpeech.QUEUE_ADD, null, id) != TextToSpeech.SUCCESS) {
                Log.w(TAG, "Speech error ${TextToSpeech.ERROR} for ${item.key}: not accepted")
                return true
            }
            val outcome = withTimeoutOrNull(SPEAK_TIMEOUT_MS) { result.await() }
            when {
                !result.isCompleted -> {
                    Log.w(TAG, "Speech for ${item.key} took too long; stopped")
                    engine.stop()
                }
                outcome == null -> Log.i(TAG, "Spoke ${item.key}")
                else -> Log.w(TAG, "Speech error $outcome for ${item.key}")
            }
        } finally {
            audio.abandonAudioFocusRequest(focus)
        }
        return true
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

    /**
     * Android ends a short foreground service after a few minutes: stop cleanly if that happens.
     * Stopping with [startId] leaves the service running if a newer start is already on its way.
     */
    override fun onTimeout(startId: Int) {
        Log.w(TAG, "Speaking took too long; stopped")
        queue.forEach { Log.i(TAG, "Skipped ${it.key}: speaking took too long") }
        queue.clear()
        worker?.cancel()
        tts?.stop()
        wakeLock.release()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf(startId)
    }

    override fun onDestroy() {
        running = false
        scope.cancel()
        tts?.shutdown()
        tts = null
        wakeLock.release()
        super.onDestroy()
    }

    companion object {
        /** True while the service exists (the wake lock is its to release). */
        @Volatile
        var running = false
            private set

        private const val CHANNEL = "speaking"
        private const val NOTIFICATION_ID = 7_200
        private const val OWN_SOUND_GRACE_MS = 6_000L
        private const val ENGINE_TIMEOUT_MS = 5_000L
        private const val SPEAK_TIMEOUT_MS = 60_000L
        private const val FOCUS_TRIES = 6
        private const val FOCUS_RETRY_MS = 500L
    }
}
