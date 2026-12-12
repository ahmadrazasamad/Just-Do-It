package com.justdoit.app.ui.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.justdoit.app.ui.common.AppIcons
import com.justdoit.app.ui.logo.FullLogo

/** The side drawer: All Tasks, each list, Manage lists, then Completed, Trash and Settings. */
@Composable
fun AppDrawer(
    state: MainUiState,
    onSelectList: (Long?) -> Unit,
    onManageLists: () -> Unit,
    onSettings: () -> Unit,
    onComingLater: (String) -> Unit,
) {
    ModalDrawerSheet(Modifier.width(300.dp)) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            FullLogo(Modifier.padding(start = 16.dp, top = 24.dp, bottom = 20.dp).width(140.dp))
            NavigationDrawerItem(
                label = { Text("All Tasks") },
                icon = { Icon(AppIcons.Checklist, contentDescription = null) },
                badge = { Count(state.totalActive) },
                selected = state.selectedList == null,
                onClick = { onSelectList(null) },
            )
            state.lists.forEach { list ->
                NavigationDrawerItem(
                    label = { Text(list.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    icon = {
                        Icon(
                            if (list.isDefault) Icons.Filled.Star else Icons.AutoMirrored.Filled.List,
                            contentDescription = if (list.isDefault) "Default list" else null,
                        )
                    },
                    badge = { Count(state.activeCounts[list.id] ?: 0) },
                    selected = state.selectedList?.id == list.id,
                    onClick = { onSelectList(list.id) },
                )
            }
            NavigationDrawerItem(
                label = { Text("Manage lists") },
                icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                selected = false,
                onClick = onManageLists,
            )
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Later("Completed", AppIcons.Checklist, "Phase 6", onComingLater)
            Later("Trash", Icons.Filled.Delete, "Phase 6", onComingLater)
            NavigationDrawerItem(
                label = { Text("Settings") },
                icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                selected = false,
                onClick = onSettings,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Count(count: Int) {
    if (count > 0) Text(count.toString(), style = MaterialTheme.typography.labelLarge)
}

/** A screen that comes in a later phase: shown dimmed, says when it comes. */
@Composable
private fun Later(label: String, icon: ImageVector, phase: String, onClick: (String) -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Icon(icon, contentDescription = null) },
        badge = { Text("Soon", style = MaterialTheme.typography.labelSmall) },
        selected = false,
        onClick = { onClick("$label comes in $phase") },
        modifier = Modifier.alpha(0.5f),
    )
}
