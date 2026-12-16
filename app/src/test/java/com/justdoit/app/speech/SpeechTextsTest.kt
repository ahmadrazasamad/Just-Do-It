package com.justdoit.app.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** What "Read reminders aloud" says. */
class SpeechTextsTest {

    @Test
    fun `the script rule is told from the letters`() {
        assertFalse(SpeechTexts.hasNonLatinLetters("Turn off geyser"))
        assertFalse(SpeechTexts.hasNonLatinLetters("Café crème, naïve résumé")) // accented Latin
        assertFalse(SpeechTexts.hasNonLatinLetters("📚 123 !!")) // no letters at all
        assertFalse(SpeechTexts.hasNonLatinLetters("Pay 5000 📱"))
        assertTrue(SpeechTexts.hasNonLatinLetters("کتاب خریدنی ہے")) // Urdu
        assertTrue(SpeechTexts.hasNonLatinLetters("Buy the کتاب today please")) // one Urdu word is enough
        assertTrue(SpeechTexts.hasNonLatinLetters("اشتر كتابا")) // Arabic
        assertTrue(SpeechTexts.hasNonLatinLetters("दूध लाना")) // Devanagari
        assertTrue(SpeechTexts.hasNonLatinLetters("买牛奶")) // Chinese
        assertTrue(SpeechTexts.hasNonLatinLetters("Call Дима")) // Cyrillic
    }

    @Test
    fun `only titles in Latin letters are read out`() {
        assertEquals("Reminder: Turn off geyser", SpeechTexts.taskReminder("Turn off geyser"))
        assertEquals("Reminder: 📚 123", SpeechTexts.taskReminder("📚 123"))
        assertEquals("Reminder", SpeechTexts.taskReminder("QA یاد دہانی"))
        assertEquals("Reminder", SpeechTexts.taskReminder("दूध लाना"))
        assertEquals("Reminder", SpeechTexts.taskReminder("买牛奶"))
    }

    @Test
    fun `the summary says the counts like its notification`() {
        assertEquals("5 tasks today, 2 of them overdue.", SpeechTexts.summaryCounts(overdue = 2, dueToday = 3))
        assertEquals("2 tasks today, 1 of them overdue.", SpeechTexts.summaryCounts(overdue = 1, dueToday = 1))
        assertEquals("3 overdue tasks.", SpeechTexts.summaryCounts(overdue = 3, dueToday = 0))
        assertEquals("1 overdue task.", SpeechTexts.summaryCounts(overdue = 1, dueToday = 0))
        assertEquals("4 tasks today.", SpeechTexts.summaryCounts(overdue = 0, dueToday = 4))
        assertEquals("1 task today.", SpeechTexts.summaryCounts(overdue = 0, dueToday = 1))
        assertEquals("5 tasks today, 2 of them overdue. Good luck!", SpeechTexts.summary(2, 3, "Good luck!"))
    }

    @Test
    fun `there are about 20 different encouraging lines`() {
        assertEquals(20, Encouragements.LINES.size)
        assertEquals(20, Encouragements.LINES.toSet().size)
        assertTrue(Encouragements.LINES.all { it.length <= 40 })
    }

    @Test
    fun `a line is never the same as the previous day's`() {
        val random = Random(42)
        var previous = -1
        val used = HashSet<Int>()
        repeat(2_000) {
            val next = Encouragements.pick(previous, random)
            assertNotEquals(previous, next)
            used += next
            previous = next
        }
        assertEquals(20, used.size) // and every line gets its turn
    }
}
