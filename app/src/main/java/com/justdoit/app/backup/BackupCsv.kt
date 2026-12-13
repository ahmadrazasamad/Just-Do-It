package com.justdoit.app.backup

import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.ui.common.RepeatChoice
import com.justdoit.app.ui.common.RepeatText
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The CSV export, for reading in Excel or Google Sheets (not for importing back: the JSON backup
 * is the restorable one). UTF-8 with a byte-order mark, so Excel shows Urdu text and emoji
 * correctly; one row per task, active, completed and in Trash.
 */
object BackupCsv {
    val HEADER = listOf(
        "List", "Title", "Note", "Status", "Due date", "Due time", "Repeat", "If I miss some",
        "Completed", "Deleted", "Created", "Last changed", "List in Trash", "Task ID", "List ID",
    )

    private const val BOM = '﻿'
    private val DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    fun write(out: OutputStream, lists: List<ListEntity>, tasks: List<TaskEntity>, zone: ZoneId) {
        val listsById = lists.associateBy { it.id }
        val writer = OutputStreamWriter(out, Charsets.UTF_8)
        writer.write(BOM.code)
        writer.write(row(HEADER))
        // Lists in their order, then each list's tasks by due date.
        val order = lists.sortedWith(compareBy({ it.trashedAt != null }, { it.sortOrder }, { it.id })).map { it.id }
        val position = order.withIndex().associate { it.value to it.index }
        val sorted = tasks.sortedWith(compareBy({ position[it.listId] ?: Int.MAX_VALUE }, { it.dueDate }, { it.dueTime }, { it.id }))
        for (task in sorted) {
            val list = listsById.getValue(task.listId)
            val repeat = RepeatChoice(task.repeatType, task.repeatInterval, task.repeatWeekdays, task.repeatIfMissed)
            writer.write(
                row(
                    listOf(
                        list.name,
                        task.title,
                        task.note.orEmpty(),
                        status(task),
                        task.dueDate.toString(),
                        task.dueTime.format(TIME),
                        RepeatText.describe(repeat, task.dueDate, Locale.ENGLISH),
                        if (task.repeats) RepeatText.ifMissed(task.repeatIfMissed) else "",
                        dateTime(task.completedAt, zone),
                        dateTime(task.trashedAt, zone),
                        dateTime(task.createdAt, zone),
                        dateTime(task.updatedAt, zone),
                        if (list.isTrashed) "Yes" else "",
                        task.uid,
                        list.uid,
                    ),
                ),
            )
        }
        writer.flush()
    }

    private fun status(task: TaskEntity): String = when {
        task.isTrashed && task.isCompleted -> "In Trash (completed)"
        task.isTrashed -> "In Trash"
        task.isCompleted -> "Completed"
        else -> "Active"
    }

    private fun dateTime(millis: Long?, zone: ZoneId): String =
        millis?.let { Instant.ofEpochMilli(it).atZone(zone).format(DATE_TIME) }.orEmpty()

    /** One CSV line (RFC 4180): fields with a comma, quote or line break are quoted. */
    fun row(fields: List<String>): String = fields.joinToString(",", postfix = "\r\n") { field ->
        if (field.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + field.replace("\"", "\"\"") + "\""
        } else {
            field
        }
    }
}
