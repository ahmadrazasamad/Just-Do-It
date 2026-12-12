package com.justdoit.app.trash

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.justdoit.app.data.PurgeCounts
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.settings.SettingsStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The automatic emptying of Trash: removes items that went to Trash more than 30 days ago,
 * unless "Empty Trash automatically" is set to Never. It uses the same code path as "Empty
 * Trash", which only ever touches items in Trash, never active or completed tasks.
 */
@Singleton
class TrashCleaner @Inject constructor(
    private val repo: TaskRepository,
    private val settings: SettingsStore,
) {
    /** Returns what was removed, or null when the setting is Never. */
    suspend fun run(): PurgeCounts? = if (settings.trashAutoEmptyNow()) repo.deleteExpiredTrash() else null
}

/** Runs [TrashCleaner] once a day (WorkManager), also when the app isn't open. */
class TrashCleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface Dependencies {
        fun trashCleaner(): TrashCleaner
    }

    override suspend fun doWork(): Result {
        EntryPointAccessors.fromApplication(applicationContext, Dependencies::class.java).trashCleaner().run()
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "trash-cleanup"

        /** Schedules the daily run; an existing schedule is kept, so this is safe at every start. */
        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<TrashCleanupWorker>(1, TimeUnit.DAYS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }
}
