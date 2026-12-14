package com.justdoit.app.devtools

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.justdoit.app.ui.settings.SectionTitle
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch
import java.text.NumberFormat
import javax.inject.Inject

/**
 * Debug builds only: a "Developer" section at the bottom of Settings to add the 20,000 test
 * tasks for the speed test, add sample tasks for screenshots, and remove them all again. Each
 * action asks first, and removing only ever touches tasks this section made (see [TestData]).
 */
class DebugDevTools @Inject constructor(private val data: TestData) : DevTools {

    private enum class Ask { SPEED, SAMPLES, REMOVE }

    @Composable
    override fun SettingsSection() {
        val scope = rememberCoroutineScope()
        val number = remember { NumberFormat.getIntegerInstance() }
        var count by remember { mutableIntStateOf(-1) }
        var busy by remember { mutableStateOf<String?>(null) }
        var progress by remember { mutableIntStateOf(0) }
        var result by remember { mutableStateOf<String?>(null) }
        var ask by remember { mutableStateOf<Ask?>(null) }

        LaunchedEffect(Unit) { count = data.count() }

        fun run(label: String, block: suspend () -> String) {
            busy = label
            progress = 0
            result = null
            scope.launch {
                result = try {
                    block()
                } catch (e: Exception) {
                    "Failed: ${e.message}"
                }
                count = data.count()
                busy = null
            }
        }

        SectionTitle("Developer (debug builds only)")
        val idle = busy == null
        ListItem(
            modifier = Modifier.padding(0.dp),
            leadingContent = { Icon(Icons.Filled.Add, contentDescription = null) },
            supportingContent = { Text("For the speed test: 12,000 active, 7,000 completed, 1,000 in Trash") },
            headlineContent = {
                TextButton(onClick = { ask = Ask.SPEED }, enabled = idle) { Text("Add 20,000 test tasks") }
            },
        )
        ListItem(
            leadingContent = { Icon(Icons.Filled.Star, contentDescription = null) },
            supportingContent = { Text("About 20 made-up tasks around today, for screenshots") },
            headlineContent = {
                TextButton(onClick = { ask = Ask.SAMPLES }, enabled = idle) { Text("Add sample tasks") }
            },
        )
        ListItem(
            leadingContent = { Icon(Icons.Filled.Delete, contentDescription = null) },
            supportingContent = {
                Text(if (count < 0) "Counting…" else "${number.format(count)} test tasks now. Your own tasks are never touched.")
            },
            headlineContent = {
                TextButton(onClick = { ask = Ask.REMOVE }, enabled = idle && count > 0) { Text("Remove test tasks") }
            },
        )
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            busy?.let { label ->
                Text(label, style = MaterialTheme.typography.bodyMedium)
                if (progress > 0) {
                    LinearProgressIndicator(progress = { progress / 20_000f }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary) }
        }

        when (ask) {
            Ask.SPEED -> Confirm(
                title = "Add 20,000 test tasks?",
                text = "They go in with your real tasks, spread over your lists. Each one is marked, so " +
                    "\"Remove test tasks\" deletes exactly them later. Reminders and backups will include them until then.",
                action = "Add",
                onConfirm = {
                    run("Adding 20,000 test tasks…") {
                        val ms = data.addSpeedTestTasks { progress = it }
                        "Added 20,000 test tasks in ${"%.1f".format(ms / 1000.0)} s"
                    }
                },
                onDismiss = { ask = null },
            )
            Ask.SAMPLES -> Confirm(
                title = "Add sample tasks?",
                text = "About 20 made-up tasks around today: overdue, today, upcoming, completed and in Trash. " +
                    "They're marked, so \"Remove test tasks\" deletes them too.",
                action = "Add",
                onConfirm = { run("Adding sample tasks…") { "Added ${data.addSampleTasks()} sample tasks" } },
                onDismiss = { ask = null },
            )
            Ask.REMOVE -> Confirm(
                title = "Remove ${number.format(count)} test tasks?",
                text = "Deletes for good every task made by these developer buttons, wherever it is " +
                    "(active, completed or in Trash). Your own tasks and lists are not touched.",
                action = "Remove",
                onConfirm = { run("Removing test tasks…") { "Removed ${number.format(data.removeAll())} test tasks" } },
                onDismiss = { ask = null },
            )
            null -> Unit
        }
    }

    @Composable
    private fun Confirm(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text(action) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DevToolsModule {
    @Binds
    abstract fun devTools(tools: DebugDevTools): DevTools
}
