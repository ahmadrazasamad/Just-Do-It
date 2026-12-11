package com.justdoit.app.data

import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.THURSDAY
import java.time.DayOfWeek.TUESDAY
import java.time.LocalDate

class RepeatRulesTest {

    private fun d(text: String) = LocalDate.parse(text)

    private fun rule(type: RepeatType, anchor: String, interval: Int = 1, weekdays: Int = 0, ifMissed: IfMissed = IfMissed.SKIP) =
        RepeatRule(type, interval, weekdays, d(anchor), ifMissed)

    /** The next [count] dates after [start], one step at a time. */
    private fun steps(rule: RepeatRule, start: String, count: Int): List<LocalDate> =
        generateSequence(d(start)) { RepeatRules.nextAfter(rule, it) }.drop(1).take(count).toList()

    @Test
    fun `daily with interval`() {
        assertEquals(listOf(d("2026-12-14"), d("2026-12-17")), steps(rule(RepeatType.DAILY, "2026-12-11", 3), "2026-12-11", 2))
    }

    @Test
    fun `weekly keeps the chosen weekdays`() {
        val r = rule(RepeatType.WEEKLY, "2026-12-07", weekdays = Weekdays.of(MONDAY, THURSDAY)) // Mon 7 Dec
        assertEquals(
            listOf(d("2026-12-10"), d("2026-12-14"), d("2026-12-17"), d("2026-12-21")),
            steps(r, "2026-12-07", 4),
        )
    }

    @Test
    fun `every 2 weeks keeps the weekdays in every other week`() {
        val r = rule(RepeatType.WEEKLY, "2026-12-08", interval = 2, weekdays = Weekdays.of(TUESDAY, FRIDAY)) // Tue 8 Dec
        assertEquals(
            listOf(d("2026-12-11"), d("2026-12-22"), d("2026-12-25"), d("2027-01-05")),
            steps(r, "2026-12-08", 4),
        )
    }

    @Test
    fun `monthly on the 31st uses the last day of short months and returns to the 31st`() {
        val r = rule(RepeatType.MONTHLY, "2026-01-31")
        assertEquals(
            listOf(d("2026-02-28"), d("2026-03-31"), d("2026-04-30"), d("2026-05-31")),
            steps(r, "2026-01-31", 4),
        )
        // Leap year February.
        assertEquals(d("2028-02-29"), RepeatRules.nextAfter(r, d("2028-01-31")))
    }

    @Test
    fun `every 3 months`() {
        val r = rule(RepeatType.MONTHLY, "2026-11-30", interval = 3)
        assertEquals(listOf(d("2027-02-28"), d("2027-05-30"), d("2027-08-30")), steps(r, "2026-11-30", 3))
    }

    @Test
    fun `yearly on 29 February falls on 28 February in other years`() {
        val r = rule(RepeatType.YEARLY, "2028-02-29")
        assertEquals(
            listOf(d("2029-02-28"), d("2030-02-28"), d("2031-02-28"), d("2032-02-29")),
            steps(r, "2028-02-29", 4),
        )
    }

    @Test
    fun `completing early doesn't shift the schedule`() {
        // Weekly on Friday, due Fri 11 Dec, done Wed 9 Dec: next is Fri 18 Dec.
        val r = rule(RepeatType.WEEKLY, "2026-12-11", weekdays = Weekdays.of(FRIDAY))
        assertEquals(d("2026-12-18"), RepeatRules.nextOccurrence(r, d("2026-12-11"), today = d("2026-12-09")))
    }

    @Test
    fun `skip jumps to the next date that's today or later`() {
        val r = rule(RepeatType.WEEKLY, "2026-01-31", weekdays = Weekdays.of(d("2026-01-31").dayOfWeek)) // Saturdays
        // Due Sat 31 Jan, completed Fri 11 Dec: next is Sat 12 Dec.
        assertEquals(d("2026-12-12"), RepeatRules.nextOccurrence(r, d("2026-01-31"), today = d("2026-12-11")))
        // Today itself counts as "today or later".
        val daily = rule(RepeatType.DAILY, "2026-12-01")
        assertEquals(d("2026-12-11"), RepeatRules.nextOccurrence(daily, d("2026-12-01"), today = d("2026-12-11")))
    }

    @Test
    fun `catch up returns the very next date even in the past`() {
        val r = rule(RepeatType.WEEKLY, "2026-01-31", weekdays = Weekdays.of(d("2026-01-31").dayOfWeek), ifMissed = IfMissed.CATCH_UP)
        assertEquals(d("2026-02-07"), RepeatRules.nextOccurrence(r, d("2026-01-31"), today = d("2026-12-11")))
    }

    @Test
    fun `catch up on a monthly 31st keeps the month-end rule`() {
        val r = rule(RepeatType.MONTHLY, "2026-01-31", ifMissed = IfMissed.CATCH_UP)
        assertEquals(d("2026-02-28"), RepeatRules.nextOccurrence(r, d("2026-01-31"), today = d("2026-12-11")))
        assertEquals(d("2026-03-31"), RepeatRules.nextOccurrence(r, d("2026-02-28"), today = d("2026-12-11")))
    }

    @Test
    fun `skip on a monthly 31st lands on the anchor day`() {
        val r = rule(RepeatType.MONTHLY, "2026-01-31")
        assertEquals(d("2026-12-31"), RepeatRules.nextOccurrence(r, d("2026-01-31"), today = d("2026-12-11")))
    }
}
