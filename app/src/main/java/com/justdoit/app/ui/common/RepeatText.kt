package com.justdoit.app.ui.common

import com.justdoit.app.data.Weekdays
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** A repeat rule as the edit screen holds it. */
data class RepeatChoice(
    val type: RepeatType = RepeatType.NONE,
    val interval: Int = 1,
    /** WEEKLY only: chosen days as bits, see [Weekdays]. */
    val weekdays: Int = 0,
    val ifMissed: IfMissed = IfMissed.SKIP,
) {
    val repeats: Boolean get() = type != RepeatType.NONE

    /** Why the rule can't be used yet, or null when it's fine. */
    val problem: String?
        get() = when {
            !repeats -> null
            interval !in 1..MAX_INTERVAL -> "Pick a number from 1 to $MAX_INTERVAL"
            type == RepeatType.WEEKLY && weekdays and Weekdays.ALL == 0 -> "Pick at least one day"
            else -> null
        }

    companion object {
        const val MAX_INTERVAL = 999
    }
}

/** Plain-language repeat descriptions: "Every 2 weeks on Mon, Fri". */
object RepeatText {

    /** Weekdays in display order (weeks start on Monday, like the repeat rules). */
    val WEEK: List<DayOfWeek> = DayOfWeek.entries

    fun describe(choice: RepeatChoice, due: LocalDate, locale: Locale = Locale.getDefault()): String {
        val n = choice.interval
        return when (choice.type) {
            RepeatType.NONE -> "Doesn't repeat"
            RepeatType.DAILY -> if (n == 1) "Every day" else "Every $n days"
            RepeatType.WEEKLY -> {
                val every = if (n == 1) "Every week" else "Every $n weeks"
                val days = WEEK.filter { Weekdays.contains(choice.weekdays, it) }
                when {
                    days.isEmpty() -> every
                    days.size == 7 -> "$every on every day"
                    else -> "$every on " + days.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
                }
            }
            RepeatType.MONTHLY -> {
                val every = if (n == 1) "Every month" else "Every $n months"
                val day = due.dayOfMonth
                "$every on the ${ordinal(day)}" + if (day > 28) " (or the last day)" else ""
            }
            RepeatType.YEARLY -> {
                val every = if (n == 1) "Every year" else "Every $n years"
                val leapDay = due.monthValue == 2 && due.dayOfMonth == 29
                "$every on ${due.dayOfMonth} ${due.month.getDisplayName(TextStyle.SHORT, locale)}" +
                    if (leapDay) " (28 Feb in other years)" else ""
            }
        }
    }

    /** The unit next to "Every [N]" in the repeat dialog. */
    fun unit(type: RepeatType, interval: Int): String {
        val one = interval == 1
        return when (type) {
            RepeatType.NONE -> ""
            RepeatType.DAILY -> if (one) "day" else "days"
            RepeatType.WEEKLY -> if (one) "week" else "weeks"
            RepeatType.MONTHLY -> if (one) "month" else "months"
            RepeatType.YEARLY -> if (one) "year" else "years"
        }
    }

    fun ifMissed(choice: IfMissed): String = when (choice) {
        IfMissed.SKIP -> "Skip to the next one"
        IfMissed.CATCH_UP -> "Catch up on each one"
    }

    /** 1st, 2nd, 3rd, 4th, … 11th, 12th, 13th, … 21st, 22nd, 23rd, … 31st. */
    fun ordinal(day: Int): String {
        val suffix = if (day % 100 in 11..13) {
            "th"
        } else {
            when (day % 10) {
                1 -> "st"
                2 -> "nd"
                3 -> "rd"
                else -> "th"
            }
        }
        return "$day$suffix"
    }
}
