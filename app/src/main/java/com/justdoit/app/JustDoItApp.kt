package com.justdoit.app

import android.app.Application
import androidx.work.Configuration
import com.justdoit.app.backup.BackupManager
import com.justdoit.app.backup.BackupNotifications
import com.justdoit.app.backup.BackupWorker
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.data.settings.ThemeSetting
import com.justdoit.app.reminders.ApplicationScope
import com.justdoit.app.reminders.ReminderNotifications
import com.justdoit.app.reminders.ReminderScheduler
import com.justdoit.app.speech.SpeechRechecker
import com.justdoit.app.speech.SpeechWaiting
import com.justdoit.app.trash.TrashCleanupWorker
import com.justdoit.app.widget.WidgetRefresh
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The application class. Hilt builds the app-wide dependency graph from here. It also gives
 * WorkManager its configuration, so WorkManager starts when first used (the default start-up
 * provider is removed in the manifest).
 */
@HiltAndroidApp
class JustDoItApp : Application(), Configuration.Provider {

    @Inject lateinit var repo: TaskRepository
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var notifications: ReminderNotifications
    @Inject lateinit var theme: ThemeSetting
    @Inject lateinit var backup: BackupManager
    @Inject lateinit var backupNotifications: BackupNotifications
    @Inject lateinit var speechWaiting: SpeechWaiting
    @Inject lateinit var speechRechecker: SpeechRechecker
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    override val workManagerConfiguration: Configuration get() = Configuration.Builder().build()

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        // The Light/Dark choice, before any screen opens.
        theme.applySaved()
        notifications.createChannels()
        // Trash items older than 30 days are removed once a day (unless set to Never).
        TrashCleanupWorker.schedule(this)
        // The daily backup into the chosen folder (skipped when nothing changed).
        backupNotifications.createChannel()
        BackupWorker.schedule(this)
        scope.launch { backup.checkFolder() }
        // Whenever lists, tasks or the summary settings change (and once at start), bring the
        // alarms in step. The change counter is raised by the database itself on every change.
        scope.launch {
            combine(repo.observeChangeCounter(), settings.summary) { _, _ -> }
                .debounce(300)
                .collectLatest {
                    scheduler.sync()
                    // A reminder waiting to be read aloud is dropped once it no longer applies
                    // (task done, deleted or snoozed).
                    speechRechecker.prune()
                }
        }
        // Read aloud switched off: nothing waiting is spoken any more.
        scope.launch { settings.readAloud.collect { on -> if (!on) speechWaiting.clear() } }
        // The home-screen widget follows the tasks and the Light/Dark choice.
        scope.launch {
            combine(repo.observeChangeCounter(), theme.choice) { _, _ -> }
                .debounce(500)
                .collectLatest { WidgetRefresh.now(this@JustDoItApp) }
        }
        scope.launch { WidgetRefresh.publishPreview(this@JustDoItApp) }
    }
}
