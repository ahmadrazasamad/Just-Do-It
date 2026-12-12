package com.justdoit.app.ui.common

import com.justdoit.app.data.db.entity.TaskEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/** Today is Fri 11 Dec 2026, 10:00. */
class DueTest {

    private val now = LocalDateTime.of(2026, 12, 11, 10, 0)
    private val today = now.toLocalDate()

    private fun group(date: String, time: String) = DueGroups.groupOf(LocalDate.parse(date), LocalTime.parse(time), now)

    @Test
    fun `groups by due date and time`() {
        assertEquals(DueGroup.OVERDUE, group("2026-01-31", "09:00"))
        assertEquals(DueGroup.OVERDUE, group("2026-12-10", "23:59"))
        assertEquals(DueGroup.OVERDUE, group("2026-12-11", "09:59")) // earlier today: overdue
        assertEquals(DueGroup.TODAY, group("2026-12-11", "10:00")) // due right now: not yet
        assertEquals(DueGroup.TODAY, group("2026-12-11", "23:59"))
        assertEquals(DueGroup.TOMORROW, group("2026-12-12", "00:00"))
        assertEquals(DueGroup.UPCOMING, group("2026-12-13", "08:00"))
        assertEquals(DueGroup.UPCOMING, group("2027-06-01", "08:00"))
    }

    @Test
    fun `a task becomes overdue once its time has passed`() {
        val date = LocalDate.parse("2026-12-11")
        val time = LocalTime.parse("10:00")
        assertEquals(DueGroup.TODAY, DueGroups.groupOf(date, time, now))
        assertEquals(DueGroup.OVERDUE, DueGroups.groupOf(date, time, now.plusMinutes(1)))
    }

    @Test
    fun `groups come in screen order and keep the task order`() {
        fun task(id: Long, date: String, time: String) = TaskEntity(
            id = id, uid = "u$id", listId = 1, title = "t$id", dueDate = LocalDate.parse(date), dueTime = LocalTime.parse(time),
            createdAt = 0, updatedAt = 0, sortOrder = id,
        )
        val tasks = listOf(
            task(1, "2026-12-01", "08:00"),
            task(2, "2026-12-11", "08:00"),
            task(3, "2026-12-11", "18:00"),
            task(4, "2026-12-11", "19:00"),
            task(5, "2026-12-12", "07:00"),
            task(6, "2026-12-20", "07:00"),
        )
        val groups = DueGroups.group(tasks, now)
        assertEquals(listOf(DueGroup.OVERDUE, DueGroup.TODAY, DueGroup.TOMORROW, DueGroup.UPCOMING), groups.map { it.first })
        assertEquals(listOf(listOf(1L, 2L), listOf(3L, 4L), listOf(5L), listOf(6L)), groups.map { g -> g.second.map { it.id } })
        assertEquals(emptyList<Any>(), DueGroups.group(emptyList(), now))
    }

    @Test
    fun `dates read as today, tomorrow, yesterday or a short date`() {
        val f = DueFormat(is24Hour = true, locale = Locale.UK)
        assertEquals("Today", f.date(today, today))
        assertEquals("Tomorrow", f.date(today.plusDays(1), today))
        assertEquals("Yesterday", f.date(today.minusDays(1), today))
        assertEquals("Mon 14 Dec", f.date(LocalDate.parse("2026-12-14"), today))
        assertEquals("Sat 31 Jan", f.date(LocalDate.parse("2026-01-31"), today)) // this year: no year
        assertEquals("Fri 31 Jan 2025", f.date(LocalDate.parse("2025-01-31"), today))
        assertEquals("Fri 1 Jan 2027", f.date(LocalDate.parse("2027-01-01"), today))
    }

    @Test
    fun `times follow the 12 or 24 hour setting`() {
        assertEquals("18:05", DueFormat(true, Locale.UK).time(LocalTime.of(18, 5)))
        assertEquals("6:05 PM", DueFormat(false, Locale.US).time(LocalTime.of(18, 5)))
    }

    @Test
    fun `due text per group`() {
        val f = DueFormat(true, Locale.UK)
        val t = LocalTime.of(18, 0)
        assertEquals("18:00", f.dueText(DueGroup.TODAY, today, t, today))
        assertEquals("18:00", f.dueText(DueGroup.TOMORROW, today.plusDays(1), t, today))
        assertEquals("Yesterday, 18:00", f.dueText(DueGroup.OVERDUE, today.minusDays(1), t, today))
        assertEquals("Today, 08:00", f.dueText(DueGroup.OVERDUE, today, LocalTime.of(8, 0), today))
        assertEquals("Mon 14 Dec, 18:00", f.dueText(DueGroup.UPCOMING, LocalDate.parse("2026-12-14"), t, today))
    }

    @Test
    fun `input stops growing at the limit, counting visible characters`() {
        assertEquals("abc", limitInput("abc", 3))
        assertEquals("abc", limitInput("abcd", 3))
        assertEquals("  abc", limitInput("  abcd", 3)) // leading spaces don't count
        assertEquals("abc  ", limitInput("abc  ", 3)) // trailing spaces don't count
        assertEquals("👨‍👩‍👧👍🏽", limitInput("👨‍👩‍👧👍🏽🇵🇰", 2))
        assertEquals("2/3", counterText(" 👍🏽a ", 3))
    }
}
