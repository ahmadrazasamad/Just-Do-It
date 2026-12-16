package com.justdoit.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.justdoit.app.data.db.entity.ListEntity

/** "All Tasks" and every list, as one row of chips; [selectedId] null = "All Tasks". */
@Composable
fun ListFilterChips(
    lists: List<ListEntity>,
    selectedId: Long?,
    onSelect: (Long?) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val rowState = rememberLazyListState()
    // Keeps the selected chip in view (e.g. a list picked from the drawer).
    val selectedIndex = selectedId?.let { id -> lists.indexOfFirst { it.id == id } + 1 } ?: 0
    LaunchedEffect(selectedIndex, lists.size) {
        if (lists.isNotEmpty()) rowState.animateScrollToItem((selectedIndex - 1).coerceAtLeast(0))
    }
    LazyRow(
        state = rowState,
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        item(key = "all") {
            FilterChip(selected = selectedId == null, onClick = { onSelect(null) }, label = { Text("All Tasks") }, enabled = enabled)
        }
        items(lists, key = { it.id }) { list ->
            FilterChip(
                selected = selectedId == list.id,
                onClick = { onSelect(list.id) },
                label = { Text(list.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                enabled = enabled,
            )
        }
    }
}

/** A search box with a search icon and a clear button. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") }
            }
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = androidx.compose.material3.MaterialTheme.shapes.large,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .let { if (focusRequester != null) it.focusRequester(focusRequester) else it },
    )
}
