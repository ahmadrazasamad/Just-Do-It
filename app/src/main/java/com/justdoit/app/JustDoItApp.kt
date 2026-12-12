package com.justdoit.app

import android.app.Application
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.reminders.ApplicationScope
import com.justdoit.app.reminders.ReminderNotifications
import com.justdoit.app.reminders.ReminderScheduler
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The application class. Hilt builds the app-wide dependency graph from here. */
@HiltAndroidApp
class JustDoItApp : Application() {

    @Inject lateinit var repo: TaskRepository
    @Inject lateinit var settings: SettingsStore
    @Inject lateinit var scheduler: ReminderScheduler
    @Inject lateinit var notifications: ReminderNotifications
    @Inject @ApplicationScope lateinit var scope: CoroutineScope

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        notifications.createChannels()
        // Whenever lists, tasks or the summary settings change (and once at start), bring the
        // alarms in step. The change counter is raised by the database itself on every change.
        scope.launch {
            combine(repo.observeChangeCounter(), settings.summary) { _, _ -> }
                .debounce(300)
                .collectLatest { scheduler.sync() }
        }
    }
}
