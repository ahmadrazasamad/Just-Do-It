package com.justdoit.app.ui.common

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.justdoit.app.data.db.entity.TaskEntity
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The main screen's groups of active tasks, in screen order. */
enum class DueGroup(val title: String) {
    OVERDUE("Overdue"),
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    UPCOMING("Upcoming"),
}

object DueGroups {

    /** Overdue = its due date and time have passed (including earlier today). */
    fun groupOf(date: LocalDate, time: LocalTime, now: LocalDateTime): DueGroup {
        val today = now.toLocalDate()
        return when {
            date.atTime(time).isBefore(now) -> DueGroup.OVERDUE
            date == today -> DueGroup.TODAY
            date == today.plusDays(1) -> DueGroup.TOMORROW
            else -> DueGroup.UPCOMING
        }
    }

    /**
     * Splits tasks (already sorted by due date and time) into the non-empty groups, keeping
     * their order inside each group.
     */
    fun group(tasks: List<TaskEntity>, now: LocalDateTime): List<Pair<DueGroup, List<TaskEntity>>> =
        tasks.groupBy { groupOf(it.dueDate, it.dueTime, now) }
            .toSortedMap()
            .map { (group, items) -> group to items }
}

/**
 * Formats due dates and times for the screen. Times follow the phone's 12/24-hour setting.
 * Dates look like "Sat 31 Jan", with the year added when it isn't this year.
 */
class DueFormat(private val is24Hour: Boolean, val locale: Locale) {
    private val time24 = DateTimeFormatter.ofPattern("HH:mm", locale)
    private val time12 = DateTimeFormatter.ofPattern("h:mm a", locale)
    private val dateThisYear = DateTimeFormatter.ofPattern("EEE d MMM", locale)
    private val dateOtherYear = DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)
    private val fullDate = DateTimeFormatter.ofPattern("EEE d MMM yyyy", locale)

    fun time(time: LocalTime): String = (if (is24Hour) time24 else time12).format(time)

    /** "Today", "Tomorrow", "Yesterday", or a date such as "Sat 31 Jan" / "Sat 31 Jan 2026". */
    fun date(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> (if (date.year == today.year) dateThisYear else dateOtherYear).format(date)
    }

    /** A date without "Today" or "Tomorrow": "Sat 31 Jan", or "Sat 31 Jan 2027" in another year. */
    fun plainDate(date: LocalDate, today: LocalDate): String =
        (if (date.year == today.year) dateThisYear else dateOtherYear).format(date)

    /** Always with the year: "Sat 31 Jan 2026". */
    fun fullDate(date: LocalDate): String = fullDate.format(date)

    /**
     * Under a completed task. Done on its due day: both times, "Due 2:00 pm · done 3:15 pm".
     * Done on another day (late or early): both dates, "Due Sat 31 Jan · done Fri 11 Dec", with
     * the years when they differ: "Due Thu 31 Dec 2026 · done Fri 1 Jan 2027".
     */
    fun doneText(dueDate: LocalDate, dueTime: LocalTime, done: LocalDateTime): String =
        if (done.toLocalDate() == dueDate) {
            "Due ${time(dueTime)} · done ${time(done.toLocalTime())}"
        } else {
            // The year only when the two dates are in different years, so the line fits.
            val sameYear = dueDate.year == done.year
            fun day(date: LocalDate) = if (sameYear) date.format(dateThisYear) else fullDate(date)
            "Due ${day(dueDate)} · done ${day(done.toLocalDate())}"
        }

    /** The due text under a task in its group: just the time for Today/Tomorrow, else date and time. */
    fun dueText(group: DueGroup, date: LocalDate, time: LocalTime, today: LocalDate): String = when (group) {
        DueGroup.TODAY, DueGroup.TOMORROW -> time(time)
        DueGroup.OVERDUE, DueGroup.UPCOMING -> "${date(date, today)}, ${time(time)}"
    }
}

/**
 * A [DueFormat] for the phone's current 12/24-hour setting and language. A change of the 12/24-hour
 * setting isn't a configuration change, so it's read again whenever the screen resumes (the
 * setting can only change while the app is in the background).
 */
@Composable
fun rememberDueFormat(): DueFormat {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    var is24Hour by remember { mutableStateOf(DateFormat.is24HourFormat(context)) }
    LifecycleResumeEffect(context) {
        is24Hour = DateFormat.is24HourFormat(context)
        onPauseOrDispose { }
    }
    val locale: Locale = configuration.locales[0]
    return remember(is24Hour, locale) { DueFormat(is24Hour, locale) }
}
