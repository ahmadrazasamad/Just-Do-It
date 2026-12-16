package com.justdoit.app.ui.common

import com.justdoit.app.trash.TrashTexts
import com.justdoit.app.trash.deleteForeverText
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

/** Texts for Phase 6: highlights, done dates, Trash countdowns and confirmations. */
class Phase6TextTest {

    // ---- Highlights --------------------------------------------------------------------------

    private fun marked(text: String, query: String): List<String> =
        Highlight.ranges(text, query).map { text.substring(it.first, it.last + 1) }

    @Test
    fun `highlights the start of words only`() {
        assertEquals(listOf("Buy"), marked("Buying milk, rebuy later", "buy"))
        assertEquals(listOf("Buy", "milk"), marked("Buying milk", "milk buy"))
        assertEquals(emptyList<String>(), marked("rebuy", "buy"))
    }

    @Test
    fun `ignores capitals and accents`() {
        assertEquals(listOf("Café"), marked("Café time", "cafe"))
        assertEquals(listOf("cafe"), marked("cafe time", "CAFÉ"))
    }

    @Test
    fun `works with Urdu`() {
        assertEquals(listOf("کتاب"), marked("نئی کتاب خریدنی ہے", "کتاب"))
    }

    @Test
    fun `nothing typed highlights nothing`() {
        assertEquals(emptyList<IntRange>(), Highlight.ranges("Anything", "  "))
    }

    @Test
    fun `a note snippet starts near the first match`() {
        val note = "Remember to call the bank first and then pay the internet bill before Friday"
        val (snippet, ranges) = Highlight.snippet(note, Highlight.ranges(note, "internet"))
        // Cut at a word boundary about 24 characters before the match.
        assertEquals("…first and then pay the internet bill before Friday", snippet)
        assertEquals("internet", snippet.substring(ranges[0].first, ranges[0].last + 1))
    }

    // ---- Done dates ----------------------------------------------------------------------------

    private val format = DueFormat(is24Hour = false, locale = Locale.US)

    @Test
    fun `done on the due day shows both times`() {
        assertEquals(
            "Due 2:00 PM · done 3:15 PM",
            format.doneText(LocalDate.of(2026, 12, 11), LocalTime.of(14, 0), LocalDateTime.of(2026, 12, 11, 15, 15)),
        )
    }

    @Test
    fun `done late shows both dates`() {
        assertEquals(
            "Due Sat 31 Jan · done Fri 11 Dec",
            format.doneText(LocalDate.of(2026, 1, 31), LocalTime.of(9, 0), LocalDateTime.of(2026, 12, 11, 8, 0)),
        )
        assertEquals(
            "Due Thu 31 Dec 2026 · done Fri 1 Jan 2027",
            format.doneText(LocalDate.of(2026, 12, 31), LocalTime.of(9, 0), LocalDateTime.of(2027, 1, 1, 8, 0)),
        )
    }

    // ---- Trash ---------------------------------------------------------------------------------

    private val today = LocalDate.of(2026, 12, 12)

    private fun trashedDaysAgo(days: Long): Long =
        today.minusDays(days).atTime(18, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

    @Test
    fun `countdown counts calendar days`() {
        assertEquals("Deleted today · permanently deleted in 30 days", TrashTexts.countdown(trashedDaysAgo(0), today, ZoneOffset.UTC, true))
        assertEquals("Deleted yesterday · permanently deleted in 29 days", TrashTexts.countdown(trashedDaysAgo(1), today, ZoneOffset.UTC, true))
        assertEquals("Deleted 26 days ago · permanently deleted in 4 days", TrashTexts.countdown(trashedDaysAgo(26), today, ZoneOffset.UTC, true))
        assertEquals("Deleted 29 days ago · permanently deleted in 1 day", TrashTexts.countdown(trashedDaysAgo(29), today, ZoneOffset.UTC, true))
        assertEquals("Deleted 31 days ago · permanently deleted soon", TrashTexts.countdown(trashedDaysAgo(31), today, ZoneOffset.UTC, true))
    }

    @Test
    fun `set to Never, there's no countdown`() {
        assertEquals("Deleted 26 days ago", TrashTexts.countdown(trashedDaysAgo(26), today, ZoneOffset.UTC, false))
        assertEquals("", TrashTexts.movedSuffix(false))
        assertEquals(" · permanently deleted in 30 days", TrashTexts.movedSuffix(true))
    }

    @Test
    fun `delete forever always says how many completed tasks go`() {
        assertEquals("Permanently deletes 1 task (none completed). This can't be undone.", deleteForeverText(1, 0))
        assertEquals("Permanently deletes 1 task (completed). This can't be undone.", deleteForeverText(1, 1))
        assertEquals("Permanently deletes 12 tasks, including 3 completed, and 1 list. This can't be undone.", deleteForeverText(12, 3, 1))
        assertEquals("Permanently deletes 4 tasks (all completed) and 2 lists. This can't be undone.", deleteForeverText(4, 4, 2))
    }
}
