package com.justdoit.app.widget

import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.DueFormat
import com.justdoit.app.ui.common.DueGroup
import com.justdoit.app.ui.common.DueGroups
import com.justdoit.app.ui.common.countOf
import java.time.LocalDateTime

/**
 * One task in the widget: its title and when it's due ("Sat 31 Jan, 10:30 am"). An overdue
 * task's date and time are coral, as in the app.
 */
data class WidgetRow(val taskId: Long, val title: String, val due: String, val overdue: Boolean = false)

/** Everything the widget shows, worked out before it's drawn. */
data class WidgetContent(
    val rows: List<WidgetRow>,
    /** All active tasks, including any not shown (see [WidgetData.MAX_ROWS]). */
    val total: Int,
) {
    val hidden: Int get() = total - rows.size

    /** Under the title: "5 tasks", "1 task", "Nothing to do". */
    val summary: String
        get() = if (total == 0) "Nothing to do" else countOf(total, "task")
}

object WidgetData {
    /**
     * The widget shows at most this many tasks (the rest: "N more in the app"). Each row is
     * sent to the launcher, so a cap keeps the widget quick with thousands of tasks.
     */
    const val MAX_ROWS = 60

    /**
     * The active tasks, already sorted by due date and time, as one plain list: no group
     * headings and no "Today" or "Tomorrow", just each task's date and time. The only thing
     * that changes with the clock is the coral of a task whose due time has passed (the same
     * rule as the app's Overdue group).
     */
    fun build(tasks: List<TaskEntity>, now: LocalDateTime, format: DueFormat, total: Int = tasks.size): WidgetContent {
        val today = now.toLocalDate()
        return WidgetContent(
            rows = tasks.take(MAX_ROWS).map { task ->
                WidgetRow(
                    taskId = task.id,
                    title = task.title,
                    due = "${format.plainDate(task.dueDate, today)}, ${format.time(task.dueTime)}",
                    overdue = DueGroups.groupOf(task.dueDate, task.dueTime, now) == DueGroup.OVERDUE,
                )
            },
            total = maxOf(total, tasks.size.coerceAtMost(MAX_ROWS)),
        )
    }
}
