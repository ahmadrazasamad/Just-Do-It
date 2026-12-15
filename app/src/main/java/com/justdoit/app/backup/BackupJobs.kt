package com.justdoit.app.backup

import com.justdoit.app.reminders.ApplicationScope
import com.justdoit.app.ui.common.UserMessage
import com.justdoit.app.ui.common.UserMessages
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs the backup actions started from Settings, one at a time. Those that write or change
 * data (import, replace, back up, export) run in the app's own scope, so leaving Settings (Back,
 * or a tapped notification) doesn't cancel them halfway. Their result is posted to
 * [UserMessages], so it shows on Settings, or on the next screen if Settings was left.
 */
@Singleton
class BackupJobs @Inject constructor(
    @ApplicationScope private val appScope: CoroutineScope,
    private val messages: UserMessages,
) {
    private val _busy = MutableStateFlow<String?>(null)

    /** What's running ("Backing up…"), or null. Buttons wait while something runs. */
    val busy: StateFlow<String?> = _busy.asStateFlow()

    /** A result or problem to show the user. */
    fun say(text: String) = messages.post(UserMessage(text))

    /**
     * Runs [block] while showing [label]; nothing starts while another action runs. [scope] is
     * the app's scope unless a caller passes its own (only for actions that change nothing).
     * Unexpected errors become a message.
     */
    fun run(label: String, scope: CoroutineScope = appScope, block: suspend () -> Unit) {
        // Claimed before launching, so a second tap in the same frame sees it.
        if (!_busy.compareAndSet(null, label)) return
        scope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Something went wrong: ${e.message ?: e.javaClass.simpleName}")
            } finally {
                _busy.value = null
            }
        }
    }
}
