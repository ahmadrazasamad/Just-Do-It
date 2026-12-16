package com.justdoit.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.justdoit.app.backup.BackupManager
import com.justdoit.app.ui.theme.JustDoItTheme
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class BackupFolderViewModel @Inject constructor(private val manager: BackupManager) : ViewModel() {
    val folderLost: StateFlow<Boolean> = manager.folderLost

    fun check() {
        viewModelScope.launch { manager.checkFolder() }
    }
}

/**
 * Shown on the main screen while the app can't reach the backup folder (e.g. after a
 * reinstall): backups are paused until the folder is picked again in Settings.
 */
@Composable
fun BackupFolderBanner(onFix: () -> Unit, viewModel: BackupFolderViewModel = hiltViewModel()) {
    val lost by viewModel.folderLost.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.check() }
    if (!lost) return
    Surface(
        // A warning, in amber: coral is only for overdue dates and deleting.
        color = JustDoItTheme.brandColors.warningContainer,
        contentColor = JustDoItTheme.brandColors.onWarningContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(AppIcons.Folder, contentDescription = null)
            Text(
                "Backups are paused: the app can't reach the backup folder",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onFix) { Text("Fix") }
        }
    }
}
