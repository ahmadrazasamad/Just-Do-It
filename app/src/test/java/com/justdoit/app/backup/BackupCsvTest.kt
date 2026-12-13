package com.justdoit.app.backup

import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.db.entity.TaskEntity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/** The CSV export opens correctly in Excel: UTF-8 with a BOM, quoted where needed. */
class BackupCsvTest {

    private val list = ListEntity(id = 1, uid = "list-1", name = "Personal, home", sortOrder = 0, isDefault = true, createdAt = 0, updatedAt = 0)

    private fun task(id: Long, title: String, note: String? = null, completedAt: Long? = null) = TaskEntity(
        id = id, uid = "task-$id", listId = 1, title = title, note = note,
        dueDate = LocalDate.of(2026, 12, 20), dueTime = LocalTime.of(9, 5),
        repeatType = RepeatType.DAILY, repeatInterval = 2,
        completedAt = completedAt, createdAt = 0, updatedAt = 0, sortOrder = id,
    )

    private fun csv(vararg tasks: TaskEntity): ByteArray =
        ByteArrayOutputStream().also { BackupCsv.write(it, listOf(list), tasks.toList(), ZoneOffset.UTC) }.toByteArray()

    @Test
    fun `starts with the UTF-8 byte order mark`() {
        val bytes = csv(task(1, "Milk"))
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), bytes.copyOf(3))
    }

    @Test
    fun `Urdu and emoji are written as UTF-8`() {
        val text = String(csv(task(1, "کتاب خریدنی ہے 📚")), Charsets.UTF_8)
        assertTrue(text.contains("کتاب خریدنی ہے 📚"))
    }

    @Test
    fun `commas, quotes and line breaks are quoted`() {
        val lines = String(csv(task(1, "Buy \"good\" bread", note = "Two lines\nhere")), Charsets.UTF_8).removePrefix("﻿").split("\r\n")
        assertEquals(BackupCsv.HEADER.joinToString(","), lines[0])
        assertTrue(lines[1].startsWith("\"Personal, home\",\"Buy \"\"good\"\" bread\",\"Two lines\nhere\",Active,2026-12-20,09:05,Every 2 days,Skip to the next one,"))
    }

    @Test
    fun `completed tasks show when they were done`() {
        val done = task(2, "Paid", completedAt = 1_765_000_000_000)
        val line = String(csv(done), Charsets.UTF_8).split("\r\n")[1]
        assertTrue(line.contains(",Completed,"))
        assertTrue(line.contains("2025-12-06 05:46"))
    }
}
