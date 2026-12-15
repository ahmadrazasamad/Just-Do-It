package com.justdoit.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** Where a notification tap should take the user. */
sealed interface AppLink {
    /** A task's reminder: open that task's edit screen. */
    data class OpenTask(val taskId: Long) : AppLink

    /** The daily summary: show All Tasks, where Overdue is the first group. */
    data object Overdue : AppLink

    /** The monthly backup reminder: open the share sheet for the latest backup. */
    data object ShareBackup : AppLink

    /** The widget's "+": All Tasks with the quick-add sheet open. */
    data object QuickAdd : AppLink
}

/**
 * Hands a notification tap from [MainActivity] to the screens. A link stays here until the
 * screen that handles it calls [consume], so it isn't lost while the app is still starting.
 */
@Singleton
class AppLinks @Inject constructor() {
    private val _pending = MutableStateFlow<AppLink?>(null)
    val pending: StateFlow<AppLink?> = _pending.asStateFlow()

    /**
     * Reads the link (if any) from the intent that opened the activity. Returns whether there
     * was one: the app was opened from a notification or the widget, not from its icon.
     */
    fun handle(intent: Intent?): Boolean {
        intent ?: return false
        val taskId = intent.getLongExtra(EXTRA_TASK_ID, -1L)
        _pending.value = when {
            taskId >= 0 -> AppLink.OpenTask(taskId)
            intent.getBooleanExtra(EXTRA_OVERDUE, false) -> AppLink.Overdue
            intent.getBooleanExtra(EXTRA_SHARE_BACKUP, false) -> AppLink.ShareBackup
            intent.getBooleanExtra(EXTRA_QUICK_ADD, false) -> AppLink.QuickAdd
            else -> return false
        }
        return true
    }

    fun consume(link: AppLink) {
        _pending.compareAndSet(link, null)
    }

    companion object {
        private const val EXTRA_TASK_ID = "com.justdoit.app.extra.TASK_ID"
        private const val EXTRA_OVERDUE = "com.justdoit.app.extra.OVERDUE"
        private const val EXTRA_SHARE_BACKUP = "com.justdoit.app.extra.SHARE_BACKUP"
        private const val EXTRA_QUICK_ADD = "com.justdoit.app.extra.QUICK_ADD"

        fun openTask(context: Context, taskId: Long): Intent =
            activity(context, "task/$taskId").putExtra(EXTRA_TASK_ID, taskId)

        /** All Tasks (the daily summary, and the widget's title). */
        fun overdue(context: Context): Intent = activity(context, "all-tasks").putExtra(EXTRA_OVERDUE, true)

        fun quickAdd(context: Context): Intent = activity(context, "quick-add").putExtra(EXTRA_QUICK_ADD, true)

        fun shareBackup(context: Context): Intent = activity(context, "share-backup").putExtra(EXTRA_SHARE_BACKUP, true)

        /**
         * Each link gets its own data URI (justdoit://task/12, justdoit://all-tasks…). Android tells
         * PendingIntents apart by the intent (action, data, component), not by its extras, so
         * without it a task reminder, the daily summary and the backup reminder could share one
         * and open each other's screen. The activity reads the extras; the URI only keeps them apart.
         */
        private fun activity(context: Context, path: String): Intent =
            Intent(context, MainActivity::class.java)
                .setData(Uri.parse("justdoit://$path"))
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    }
}
