package com.justdoit.app.data

import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

/** A repeat rule, as stored on a task. */
data class RepeatRule(
    val type: RepeatType,
    val interval: Int = 1,
    /** WEEKLY only: chosen days as bits, see [Weekdays]. */
    val weekdays: Int = 0,
    /** The date the schedule is pinned to (keeps "the 31st" and "29 February"). */
    val anchor: LocalDate,
    val ifMissed: IfMissed = IfMissed.SKIP,
)

/** Weekday bits for weekly repeats: Monday = 1, Tuesday = 2, … Sunday = 64. */
object Weekdays {
    fun bit(day: DayOfWeek): Int = 1 shl (day.value - 1)
    fun of(vararg days: DayOfWeek): Int = days.fold(0) { acc, d -> acc or bit(d) }
    fun contains(mask: Int, day: DayOfWeek): Boolean = mask and bit(day) != 0
    const val ALL = 0b111_1111
}

/**
 * The repeat-date calculation. Pure functions, no database.
 *
 * - The next date counts from the due date, never from the day of completion.
 * - Monthly: the anchor's day of month; in shorter months the last day, and back to the anchor
 *   day when the month has it (31 Jan → 28 Feb → 31 Mar).
 * - Yearly: the anchor's month and day; 29 Feb falls on 28 Feb in other years.
 * - Weekly: the chosen weekdays, in every Nth week counted from the anchor's week (weeks start
 *   on Monday).
 */
object RepeatRules {

    /** Most steps to look ahead before giving up (only reachable with a broken rule). */
    private const val MAX_STEPS = 100_000

    /** The next scheduled date strictly after [from]. */
    fun nextAfter(rule: RepeatRule, from: LocalDate): LocalDate {
        val n = rule.interval.coerceAtLeast(1).toLong()
        return when (rule.type) {
            RepeatType.NONE -> throw IllegalArgumentException("Task doesn't repeat")
            RepeatType.DAILY -> from.plusDays(n)
            RepeatType.WEEKLY -> nextWeekly(rule, from, n)
            RepeatType.MONTHLY -> {
                // Step from the month of `from`; the day always comes from the anchor.
                val month = YearMonth.from(from).plusMonths(n)
                month.atDay(minOf(rule.anchor.dayOfMonth, month.lengthOfMonth()))
            }
            RepeatType.YEARLY -> {
                val month = YearMonth.of(from.year, rule.anchor.month).plusYears(n)
                month.atDay(minOf(rule.anchor.dayOfMonth, month.lengthOfMonth()))
            }
        }
    }

    private fun nextWeekly(rule: RepeatRule, from: LocalDate, n: Long): LocalDate {
        require(rule.weekdays and Weekdays.ALL != 0) { "Weekly repeat needs at least one day" }
        val anchorWeek = rule.anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        var day = from.plusDays(1)
        // Within (N + 1) weeks there's always a chosen day in an "on" week.
        repeat(((n + 1) * 7).toInt()) {
            val week = ChronoUnit.WEEKS.between(anchorWeek, day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)))
            if (Math.floorMod(week, n) == 0L && Weekdays.contains(rule.weekdays, day.dayOfWeek)) return day
            day = day.plusDays(1)
        }
        error("No weekly date found")
    }

    /**
     * The due date of the occurrence to create when one is completed.
     *
     * @param latestDue the latest due date in the series (active or completed, not trashed), so
     *   the same date is never created twice.
     * @param today the date of completion.
     *
     * Skip: the first scheduled date after [latestDue] that's [today] or later.
     * Catch up: simply the next scheduled date after [latestDue], even if it's in the past.
     */
    fun nextOccurrence(rule: RepeatRule, latestDue: LocalDate, today: LocalDate): LocalDate {
        var next = nextAfter(rule, latestDue)
        if (rule.ifMissed == IfMissed.SKIP) {
            var steps = 0
            while (next < today && steps++ < MAX_STEPS) next = nextAfter(rule, next)
        }
        return next
    }
}
