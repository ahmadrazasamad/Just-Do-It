package com.justdoit.app.widget

import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.DueFormat
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.Locale

/** What the home-screen widget shows. */
class WidgetDataTest {

    private val today = LocalDate.of(2026, 12, 13) // a Sunday
    private val now = today.atTime(8, 0)
    private val format = DueFormat(is24Hour = false, locale = Locale.US)

    private fun task(id: Long, date: String, time: String, title: String = "Task $id") = TaskEntity(
        id = id, uid = "t$id", listId = 1, title = title,
        dueDate = LocalDate.parse(date), dueTime = LocalTime.parse(time),
        createdAt = 0, updatedAt = 0, sortOrder = id,
    )

    @Test
    fun `one plain list with each task's date and time, no Today or Tomorrow`() {
        val tasks = listOf(
            task(1, "2026-12-12", "18:00", "Pay the bill"),
            task(2, "2026-12-13", "09:30"),
            task(3, "2026-12-14", "09:00"),
            task(4, "2027-01-02", "08:15"),
        )
        val content = WidgetData.build(tasks, now, format)
        assertEquals(listOf(1L, 2L, 3L, 4L), content.rows.map { it.taskId })
        assertEquals("Pay the bill", content.rows[0].title)
        assertEquals(
            listOf("Sat 12 Dec, 6:00 PM", "Sun 13 Dec, 9:30 AM", "Mon 14 Dec, 9:00 AM", "Sat 2 Jan 2027, 8:15 AM"),
            content.rows.map { it.due },
        )
        assertEquals("4 tasks", content.summary)
    }

    @Test
    fun `the count under the title`() {
        assertEquals("Nothing to do", WidgetData.build(emptyList(), now, format).summary)
        assertEquals("1 task", WidgetData.build(listOf(task(1, "2026-12-13", "17:30")), now, format).summary)
    }

    @Test
    fun `a long list shows the first tasks and says how many more`() {
        val many = (1L..250L).map { task(it, "2026-12-20", "08:00") }
        val content = WidgetData.build(many, now, format)
        assertEquals(WidgetData.MAX_ROWS, content.rows.size)
        assertEquals(250 - WidgetData.MAX_ROWS, content.hidden)
        assertEquals(250, content.total)
    }

    @Test
    fun `a task turns overdue once its due time has passed, as in the app`() {
        val tasks = listOf(
            task(1, "2026-12-12", "18:00"), // yesterday
            task(2, "2026-12-13", "19:12"), // today, later
            task(3, "2026-12-14", "09:00"), // tomorrow
        )
        val before = WidgetData.build(tasks, LocalDateTime.of(2026, 12, 13, 19, 11, 59), format)
        assertEquals(listOf(true, false, false), before.rows.map { it.overdue })
        val after = WidgetData.build(tasks, LocalDateTime.of(2026, 12, 13, 19, 12, 0, 50_000_000), format)
        assertEquals(listOf(true, true, false), after.rows.map { it.overdue })
        // The text itself stays a plain date and time.
        assertEquals("Sun 13 Dec, 7:12 PM", after.rows[1].due)
    }
}
