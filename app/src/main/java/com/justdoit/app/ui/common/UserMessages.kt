package com.justdoit.app.ui.common

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.receiveAsFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A short message for the snackbar, optionally with Undo. */
class UserMessage(
    val text: String,
    /** Runs when Undo is tapped; null = no Undo button. */
    val undo: (suspend () -> Unit)? = null,
)

/**
 * Messages that outlive the screen that caused them, e.g. "Moved to Trash · Undo" after
 * deleting from the edit screen, shown on the screen you go back to (main, Completed or
 * Search). Each message is shown once.
 */
@Singleton
class UserMessages @Inject constructor() {
    private val channel = Channel<UserMessage>(Channel.BUFFERED)
    val messages: Flow<UserMessage> = channel.receiveAsFlow()

    fun post(message: UserMessage) {
        channel.trySend(message)
    }
}

/**
 * Shows each message from [messages] in [host]; calls [onUndo] when Undo is tapped. A new
 * message replaces the one showing (it doesn't wait in a queue), so an Undo always belongs to
 * the action it names, the latest one.
 */
@Composable
fun ShowMessages(
    messages: Flow<UserMessage>,
    host: SnackbarHostState,
    onUndo: (UserMessage) -> Unit,
) {
    val undo by rememberUpdatedState(onUndo)
    LaunchedEffect(messages, host) {
        messages.collectLatest { message ->
            val result = host.showSnackbar(
                message = message.text,
                actionLabel = if (message.undo != null) "Undo" else null,
                withDismissAction = message.undo == null,
                duration = if (message.undo != null) SnackbarDuration.Long else SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) undo(message)
        }
    }
}
