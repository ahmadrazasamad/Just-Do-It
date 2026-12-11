package com.justdoit.app.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.justdoit.app.R
import com.justdoit.app.data.db.DatabaseSelfCheck
import com.justdoit.app.ui.logo.FullLogo
import com.justdoit.app.ui.logo.LogoIcon
import com.justdoit.app.ui.theme.JustDoItTheme

/**
 * Temporary Phase 1 home screen, to check the theme, fonts and logo on the phone, plus (Phase 3)
 * the database check. The real main screen replaces it in Phase 4. (Texts are hard-coded
 * because it's temporary.)
 */
@Composable
fun PlaceholderHomeScreen(databaseCheck: List<DatabaseSelfCheck.Line>? = null) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            FullLogo(Modifier.width(260.dp))

            Spacer(Modifier.height(32.dp))
            DatabaseCheck(databaseCheck)

            Spacer(Modifier.height(40.dp))
            Text("Phase 1: foundation", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Headings use Century Gothic Bold. Task text and body text use the phone's default font.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (isSystemInDarkTheme()) "Dark theme" else "Light theme",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(24.dp))
            SampleTaskCard()

            Spacer(Modifier.height(24.dp))
            LogoComparison()

            Spacer(Modifier.height(24.dp))
            Button(onClick = {}) { Text("Sample button") }
        }
    }
}

/** Phase 3: the database check results, one line each. */
@Composable
private fun DatabaseCheck(lines: List<DatabaseSelfCheck.Line>?) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Phase 3: database check", style = MaterialTheme.typography.titleMedium)
            if (lines == null) {
                Text("Checking…", style = MaterialTheme.typography.bodyMedium)
            } else {
                lines.forEach { line ->
                    Text(
                        text = (if (line.ok) "✓ " else "✗ ") + line.text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (line.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

/** A mock task row, to judge surfaces, secondary text and the overdue color. */
@Composable
private fun SampleTaskCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Sample task title", style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Yesterday",
                    style = MaterialTheme.typography.bodySmall,
                    color = JustDoItTheme.brandColors.overdue,
                )
                Text(
                    text = "Personal",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/**
 * The logo icon twice: drawn in Compose (left) and from the XML vector drawable (right).
 * They should look identical in both themes; the drawable gets its colors from values-night.
 */
@Composable
private fun LogoComparison() {
    Row(
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LogoIcon(Modifier.size(56.dp), contentDescription = "Logo drawn in Compose")
        Image(
            painter = painterResource(R.drawable.logo_icon),
            contentDescription = "Logo from the vector drawable",
            modifier = Modifier.size(56.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceholderHomeScreenPreview() {
    JustDoItTheme { PlaceholderHomeScreen() }
}
