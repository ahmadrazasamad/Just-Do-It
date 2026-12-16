package com.justdoit.app.ui.edit

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.justdoit.app.data.Weekdays
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.ui.common.RepeatChoice
import com.justdoit.app.ui.common.RepeatText
import com.justdoit.app.ui.theme.JustDoItTheme
import com.justdoit.app.ui.theme.inHeadingFont
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Picks how a task repeats: none / daily / weekly (with days) / monthly / yearly, every N, and
 * "If I miss some". [due] is the task's due date (or its repeat anchor), for the descriptions
 * and as the starting weekday for a new weekly rule.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatDialog(
    initial: RepeatChoice,
    due: LocalDate,
    onDone: (RepeatChoice) -> Unit,
    onDismiss: () -> Unit,
) {
    var type by rememberSaveable { mutableStateOf(initial.type) }
    var intervalText by rememberSaveable { mutableStateOf(initial.interval.toString()) }
    var weekdays by rememberSaveable {
        mutableIntStateOf(if (initial.weekdays != 0) initial.weekdays else Weekdays.of(due.dayOfWeek))
    }
    var ifMissed by rememberSaveable { mutableStateOf(initial.ifMissed) }

    val interval = intervalText.toIntOrNull() ?: 0
    val choice = RepeatChoice(
        type = type,
        interval = if (type == RepeatType.NONE) 1 else interval,
        weekdays = if (type == RepeatType.WEEKLY) weekdays else 0,
        ifMissed = ifMissed,
    )
    val problem = choice.problem

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repeat") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RepeatType.entries.forEach { t ->
                        FilterChip(
                            selected = type == t,
                            onClick = { type = t },
                            label = { Text(typeLabel(t)) },
                        )
                    }
                }

                if (type != RepeatType.NONE) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Every", style = MaterialTheme.typography.bodyLarge)
                        OutlinedTextField(
                            value = intervalText,
                            onValueChange = { text -> intervalText = text.filter(Char::isDigit).take(3) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MaterialTheme.typography.bodyLarge.copy(textAlign = TextAlign.Center),
                            modifier = Modifier.width(80.dp).semantics { contentDescription = "Repeat every" },
                        )
                        Text(RepeatText.unit(type, interval), style = MaterialTheme.typography.bodyLarge)
                    }
                }

                if (type == RepeatType.WEEKLY) {
                    WeekdayPicker(weekdays, onChange = { weekdays = it })
                }

                if (type != RepeatType.NONE) {
                    Text(
                        if (problem == null) RepeatText.describe(choice, due, LocalConfiguration.current.locales[0]) else problem,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (problem == null) MaterialTheme.colorScheme.primary else JustDoItTheme.brandColors.warning,
                    )
                    HorizontalDivider()
                    Column(Modifier.selectableGroup()) {
                        Text("If I miss some", style = MaterialTheme.typography.titleSmall.inHeadingFont())
                        MissedOption(
                            IfMissed.SKIP,
                            "After a late completion, the next one is the next date from today on.",
                            ifMissed,
                        ) { ifMissed = it }
                        MissedOption(
                            IfMissed.CATCH_UP,
                            "Every missed one still counts, one at a time, even if its date has passed.",
                            ifMissed,
                        ) { ifMissed = it }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onDone(choice) }, enabled = problem == null) { Text("Done") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun WeekdayPicker(weekdays: Int, onChange: (Int) -> Unit) {
    // The phone's language, read in composition so the names follow a change of language.
    val locale = LocalConfiguration.current.locales[0]
    // Two rows (4 + 3), so every day is a full 48dp touch target: the dialog is too narrow for
    // seven 48dp cells in one row.
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        RepeatText.WEEK.chunked(4).forEach { row ->
            Row {
                row.forEach { day -> DayToggle(day, weekdays, locale, onChange) }
            }
        }
    }
}

@Composable
private fun DayToggle(day: java.time.DayOfWeek, weekdays: Int, locale: Locale, onChange: (Int) -> Unit) {
    val on = Weekdays.contains(weekdays, day)
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(width = 56.dp, height = 48.dp)
            .toggleable(
                value = on,
                role = Role.Checkbox,
                onValueChange = { onChange(if (it) weekdays or Weekdays.bit(day) else weekdays and Weekdays.bit(day).inv()) },
            )
            .semantics { contentDescription = day.getDisplayName(TextStyle.FULL, locale) },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (on) colors.primary else Color.Transparent)
                .border(1.dp, if (on) colors.primary else colors.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.getDisplayName(TextStyle.NARROW, locale),
                style = MaterialTheme.typography.labelLarge,
                color = if (on) colors.onPrimary else colors.onSurface,
            )
        }
    }
}

@Composable
private fun MissedOption(value: IfMissed, explanation: String, selected: IfMissed, onSelect: (IfMissed) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .selectable(selected = selected == value, onClick = { onSelect(value) }, role = Role.RadioButton)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected == value, onClick = null)
        Column(Modifier.padding(start = 12.dp)) {
            Text(RepeatText.ifMissed(value), style = MaterialTheme.typography.bodyLarge)
            Text(explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun typeLabel(type: RepeatType): String = when (type) {
    RepeatType.NONE -> "None"
    RepeatType.DAILY -> "Daily"
    RepeatType.WEEKLY -> "Weekly"
    RepeatType.MONTHLY -> "Monthly"
    RepeatType.YEARLY -> "Yearly"
}
