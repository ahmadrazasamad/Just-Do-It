package com.justdoit.app.reminders

import com.justdoit.app.data.ReminderSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class ReminderPlanTest {

    private val zone = ZoneId.of("Asia/Karachi")
    private fun at(text: String): Long = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun alarmsAreFutureOnlySoonestFirstAndCapped() {
        val now = at("2026-12-11T10:00")
        val slots = listOf(
            ReminderSlot(1, at("2026-12-12T09:00")),
            ReminderSlot(2, at("2026-12-11T09:59")), // already passed: no alarm
            ReminderSlot(3, at("2026-12-11T10:30")),
            ReminderSlot(4, at("2026-12-20T08:00")),
        )
        assertEquals(listOf(3L, 1L, 4L), ReminderPlan.alarmsToSet(slots, now).map { it.taskId })
        assertEquals(listOf(3L, 1L), ReminderPlan.alarmsToSet(slots, now, max = 2).map { it.taskId })
    }

    @Test
    fun firedAlarmOnlyCountsIfTheTaskStillRemindsThen() {
        val due = at("2026-12-11T10:00")
        assertTrue(ReminderPlan.stillDue(due, due, due + 2_000))
        // The task was moved to another time, completed or deleted meanwhile.
        assertFalse(ReminderPlan.stillDue(due + 3_600_000, due, due))
        assertFalse(ReminderPlan.stillDue(null, due, due))
    }

    @Test
    fun summaryRunsTodayIfStillAheadElseTomorrow() {
        val nine = LocalTime.of(9, 0)
        assertEquals(at("2026-12-11T09:00"), ReminderPlan.nextSummary(at("2026-12-11T08:59"), nine, zone))
        assertEquals(at("2026-12-12T09:00"), ReminderPlan.nextSummary(at("2026-12-11T09:00"), nine, zone))
        assertEquals(at("2026-12-12T09:00"), ReminderPlan.nextSummary(at("2026-12-11T23:30"), nine, zone))
    }

    @Test
    fun summaryText() {
        assertEquals("1 overdue task", ReminderPlan.summaryTitle(1, 0))
        assertEquals("3 overdue tasks", ReminderPlan.summaryTitle(3, 0))
        assertEquals("1 task today", ReminderPlan.summaryTitle(0, 1))
        assertEquals("4 tasks today", ReminderPlan.summaryTitle(0, 4))
        assertEquals("5 tasks today · 2 overdue", ReminderPlan.summaryTitle(2, 3))
        assertEquals("A, B", ReminderPlan.summaryText(listOf("A", "B")))
        assertEquals("A, B, C", ReminderPlan.summaryText(listOf("A", "B", "C")))
        assertEquals("A, B, C, …", ReminderPlan.summaryText(listOf("A", "B", "C", "D")))
    }

    @Test
    fun `the summary shows at most once a day`() {
        val nine = LocalTime.of(9, 0)
        val ten = LocalTime.of(10, 0)
        val today = java.time.LocalDate.parse("2026-12-11")
        // Shown at 9:00, then the time is changed to 10:00: not again today.
        assertEquals(at("2026-12-12T10:00"), ReminderPlan.nextSummary(at("2026-12-11T09:30"), ten, zone, shownOn = today))
        // Not shown yet today: today at 10:00.
        assertEquals(at("2026-12-11T10:00"), ReminderPlan.nextSummary(at("2026-12-11T09:30"), ten, zone, shownOn = today.minusDays(1)))
        assertEquals(at("2026-12-11T10:00"), ReminderPlan.nextSummary(at("2026-12-11T09:30"), ten, zone, shownOn = null))
        // A time zone further west makes 9:00 come round again: still once.
        val west = ZoneId.of("Europe/London")
        val nineInLondon = java.time.LocalDateTime.parse("2026-12-11T09:00").atZone(west).toInstant().toEpochMilli()
        assertTrue(ReminderPlan.nextSummary(at("2026-12-11T09:05"), nine, west, shownOn = today) > nineInLondon)
    }

    @Test
    fun `after a restart a missed summary shows once`() {
        val nine = LocalTime.of(9, 0)
        val today = java.time.LocalDate.parse("2026-12-11")
        assertTrue(ReminderPlan.summaryMissedToday(at("2026-12-11T09:40"), nine, zone, shownOn = today.minusDays(1)))
        assertTrue(ReminderPlan.summaryMissedToday(at("2026-12-11T09:00"), nine, zone, shownOn = null))
        assertFalse("already shown today", ReminderPlan.summaryMissedToday(at("2026-12-11T09:40"), nine, zone, shownOn = today))
        assertFalse("not its time yet", ReminderPlan.summaryMissedToday(at("2026-12-11T08:40"), nine, zone, shownOn = null))
    }
}
