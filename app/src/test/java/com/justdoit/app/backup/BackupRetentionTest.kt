package com.justdoit.app.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Which backup files are kept: the last 14 days plus the first backup of every month, forever. */
class BackupRetentionTest {

    private fun name(date: String, time: String = "09:30", index: Int = 1) =
        BackupRetention.fileName(LocalDateTime.of(LocalDate.parse(date), LocalTime.parse(time)), index)

    /** Daily backups from [from] for [days] days. */
    private fun daily(from: String, days: Long): List<String> =
        (0 until days).map { name(LocalDate.parse(from).plusDays(it).toString()) }

    private fun kept(names: List<String>): Set<String> = names.toSet() - BackupRetention.toDelete(names).toSet()

    @Test
    fun `names read back`() {
        val entry = BackupRetention.parse("JustDoIt-backup-2026-12-13-0930.json")!!
        assertEquals(LocalDateTime.of(2026, 12, 13, 9, 30), entry.at)
        assertEquals("JustDoIt-backup-2026-12-13-0930-2.json", name("2026-12-13", index = 2))
        assertNull(BackupRetention.parse("JustDoIt-before-replace-2026-12-13-0930.json"))
        assertNull(BackupRetention.parse("JustDoIt-backup-2026-13-45-0930.json"))
        assertNull(BackupRetention.parse("holiday photo.jpg"))
    }

    @Test
    fun `fewer than 14 backups are all kept`() {
        val names = daily("2026-12-01", 10)
        assertEquals(emptyList<String>(), BackupRetention.toDelete(names))
    }

    @Test
    fun `keeps the last 14 days plus the first of each month`() {
        // Every day from 20 Oct to 13 Dec 2026 (55 backups).
        val names = daily("2026-10-20", 55)
        val expected = daily("2026-11-30", 14).toSet() + // 30 Nov … 13 Dec
            name("2026-10-20") + // October's first (the first backup ever)
            name("2026-11-01") + // November's first
            name("2026-12-01") // December's first (also among the last 14)
        assertEquals(expected, kept(names))
    }

    @Test
    fun `monthly backups are never removed, even years later`() {
        // A first backup in each month of 2024 and 2025, then 30 daily ones now.
        val monthly = (0L until 24L).map { name(LocalDate.parse("2024-01-05").plusMonths(it).toString()) }
        val names = monthly + daily("2026-11-14", 30)
        val kept = kept(names)
        assertTrue(kept.containsAll(monthly))
        assertTrue(kept.contains(name("2026-11-14"))) // November 2026's first
        assertEquals(24 + 14 + 1, kept.size)
    }

    @Test
    fun `several backups on one day keep the newest of that day and the first of the month`() {
        val names = listOf(
            name("2026-12-01", "08:00"),
            name("2026-12-01", "12:00"),
            name("2026-12-01", "12:00", index = 2),
            name("2026-12-02", "09:00"),
            name("2026-12-02", "18:00"),
        )
        assertEquals(
            setOf(name("2026-12-01", "08:00"), name("2026-12-01", "12:00", index = 2), name("2026-12-02", "18:00")),
            kept(names),
        )
        assertEquals(name("2026-12-02", "18:00"), BackupRetention.latest(names))
    }

    @Test
    fun `other files in the folder are never touched`() {
        val others = listOf(
            "JustDoIt-before-replace-2026-01-01-0900.json",
            "JustDoIt-export-2026-01-01.json",
            "JustDoIt-tasks-2026-01-01.csv",
            "notes.txt",
        )
        val names = daily("2026-06-01", 60) + others
        val delete = BackupRetention.toDelete(names)
        assertTrue(delete.none { it in others })
        assertTrue(delete.isNotEmpty())
    }

    @Test
    fun `the newest backup is always kept`() {
        val names = daily("2025-01-01", 500)
        assertTrue(BackupRetention.latest(names)!! in kept(names))
    }
}
