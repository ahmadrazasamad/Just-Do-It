package com.justdoit.app.widget

import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.DueFormat
import java.time.LocalDate

/** One task in the widget: its title and when it's due ("Sat 31 Jan, 10:30 am"). */
data class WidgetRow(val taskId: Long, val title: String, val due: String)

/** Everything the widget shows, worked out before it's drawn. */
data class WidgetContent(
    val rows: List<WidgetRow>,
    /** All active tasks, including any not shown (see [WidgetData.MAX_ROWS]). */
    val total: Int,
) {
    val hidden: Int get() = total - rows.size

    /** Under the title: "5 tasks", "1 task", "Nothing to do". */
    val summary: String
        get() = when (total) {
            0 -> "Nothing to do"
            1 -> "1 task"
            else -> "$total tasks"
        }
}

object WidgetData {
    /**
     * The widget shows at most this many tasks (the rest: "N more in the app"). Each row is
     * sent to the launcher, so a cap keeps the widget quick with thousands of tasks.
     */
    const val MAX_ROWS = 60

    /**
     * The active tasks, already sorted by due date and time, as one plain list: no group
     * headings and no "Today" or "Tomorrow", just each task's date and time. So the widget
     * reads the same whatever the time of day and only changes when the tasks change.
     */
    fun build(tasks: List<TaskEntity>, today: LocalDate, format: DueFormat): WidgetContent =
        WidgetContent(
            rows = tasks.take(MAX_ROWS).map { task ->
                WidgetRow(
                    taskId = task.id,
                    title = task.title,
                    due = "${format.plainDate(task.dueDate, today)}, ${format.time(task.dueTime)}",
                )
            },
            total = tasks.size,
        )
}
