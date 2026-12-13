package com.justdoit.app.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.justdoit.app.data.db.entity.ListEntity
import kotlinx.coroutines.flow.first

/**
 * Rows in the list menu: five and a half show at once (plus the menu's 8dp top and bottom
 * padding), so when there are more, half of the next one peeks out and shows the menu scrolls.
 */
private val ROW_HEIGHT = 48.dp
val ListMenuMaxHeight = ROW_HEIGHT * 5.5f + 16.dp

/**
 * Choosing a task's list, like a web page's drop-down: the menu hangs right under the field,
 * as wide as it, shows about five lists and scrolls past that, with the current list marked.
 * It opens below the field (above only when there's no room below), so Title and Note stay
 * visible. If the keyboard is up, it's put away first, which leaves room below.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ListDropdownField(
    lists: List<ListEntity>,
    selectedId: Long?,
    onPick: (ListEntity) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "List",
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val open = rememberOpenAfterKeyboard { expanded = true }

    val scroll = rememberScrollState()
    ScrollToSelected(expanded, lists, selectedId, scroll)

    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { wantsOpen ->
            if (wantsOpen) open() else expanded = false
        },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = lists.firstOrNull { it.id == selectedId }?.name.orEmpty(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            scrollState = scroll,
            matchAnchorWidth = true,
            modifier = Modifier.heightIn(max = ListMenuMaxHeight),
        ) {
            ListMenuItems(lists, selectedId) {
                onPick(it)
                expanded = false
            }
        }
    }
}

/**
 * Returns an "open the menu" action that first puts the keyboard away (if it's up) and opens
 * the menu only once it has gone. Otherwise the menu is placed while the keyboard still takes
 * half the screen, opens upwards over the fields, and stays there when the keyboard closes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun rememberOpenAfterKeyboard(open: () -> Unit): () -> Unit {
    var waiting by rememberSaveable { mutableStateOf(false) }
    val imeVisible = WindowInsets.isImeVisible
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val currentOpen by rememberUpdatedState(open)
    LaunchedEffect(waiting, imeVisible) {
        if (waiting && !imeVisible) {
            waiting = false
            currentOpen()
        }
    }
    return {
        focusManager.clearFocus()
        if (imeVisible) {
            keyboard?.hide()
            waiting = true
        } else {
            currentOpen()
        }
    }
}

/** The lists as menu rows; the current one is tinted and ticked. Used by the field and quick add. */
@Composable
fun ColumnScope.ListMenuItems(lists: List<ListEntity>, selectedId: Long?, onPick: (ListEntity) -> Unit) {
    lists.forEach { list ->
        val selected = list.id == selectedId
        DropdownMenuItem(
            text = {
                Text(
                    list.name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                )
            },
            trailingIcon = if (selected) {
                { Icon(Icons.Filled.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary) }
            } else {
                null
            },
            onClick = { onPick(list) },
            modifier = Modifier
                .heightIn(min = ROW_HEIGHT)
                .then(if (selected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier),
        )
    }
}

/** When the menu opens, scrolls so the current list is in view (with the one before it above). */
@Composable
fun ScrollToSelected(expanded: Boolean, lists: List<ListEntity>, selectedId: Long?, scroll: ScrollState) {
    val rowPx = with(LocalDensity.current) { ROW_HEIGHT.toPx() }
    LaunchedEffect(expanded) {
        if (!expanded) return@LaunchedEffect
        val index = lists.indexOfFirst { it.id == selectedId }
        if (index <= 1) return@LaunchedEffect
        snapshotFlow { scroll.maxValue }.first { it > 0 && it != Int.MAX_VALUE }
        scroll.scrollTo(((index - 1) * rowPx).toInt())
    }
}
