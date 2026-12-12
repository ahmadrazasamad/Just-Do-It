package com.justdoit.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.common.openAppInfo
import com.justdoit.app.ui.common.rememberBatteryUnrestricted
import com.justdoit.app.ui.theme.JustDoItTheme

/**
 * Explains why Samsung phones can delay reminders and opens App info, where the app's battery
 * usage can be set to Unrestricted. The status updates when the user comes back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatteryHelpScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val unrestricted = rememberBatteryUnrestricted()

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
                title = { Text("Battery usage") },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (unrestricted) Icons.Filled.CheckCircle else AppIcons.BatteryAlert,
                        contentDescription = null,
                        tint = if (unrestricted) MaterialTheme.colorScheme.primary else JustDoItTheme.brandColors.overdue,
                    )
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(
                            if (unrestricted) "Unrestricted" else "Optimized",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            if (unrestricted) {
                                "Android won't put JUST DO IT to sleep. Reminders arrive on time."
                            } else {
                                "Android may put JUST DO IT to sleep. Reminders can then come late."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Text(
                "Samsung phones save battery by putting apps to sleep. A sleeping app's reminders " +
                    "can arrive late or not at all. To keep reminders on time, set the battery usage " +
                    "of JUST DO IT to Unrestricted:",
                style = MaterialTheme.typography.bodyLarge,
            )
            Step(1, "Tap Open app settings below.")
            Step(2, "Tap Battery.")
            Step(3, "Choose Unrestricted, then come back here.")

            Button(onClick = { openAppInfo(context) }, modifier = Modifier.fillMaxWidth()) {
                Text("Open app settings")
            }

            Text(
                "Also check the phone's Settings › Battery › Background usage limits: JUST DO IT " +
                    "shouldn't be in \"Sleeping apps\" or \"Deep sleeping apps\".",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Step(number: Int, text: String) {
    Row {
        Text("$number.", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.width(28.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}
