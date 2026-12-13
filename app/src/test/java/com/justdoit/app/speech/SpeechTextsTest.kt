package com.justdoit.app.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** What "Read reminders aloud" says. */
class SpeechTextsTest {

    @Test
    fun `the script is told from the letters`() {
        assertEquals(Script.LATIN, SpeechTexts.script("Turn off geyser"))
        assertEquals(Script.ARABIC, SpeechTexts.script("کتاب خریدنی ہے"))
        assertEquals(Script.ARABIC, SpeechTexts.script("کتاب لانا ہے for Ali")) // mostly Urdu letters
        assertEquals(Script.LATIN, SpeechTexts.script("Buy the کتاب today please"))
        assertEquals(Script.OTHER, SpeechTexts.script("दूध लाना"))
        assertEquals(Script.NONE, SpeechTexts.script("📚 123 !!"))
        assertEquals(Script.LATIN, SpeechTexts.script("Pay 5000 📱"))
    }

    @Test
    fun `an English reminder reads the title`() {
        assertEquals(listOf(Utterance("Reminder: Turn off geyser", SpeechTexts.ENGLISH)), SpeechTexts.taskReminder("Turn off geyser", hasUrduVoice = false))
    }

    @Test
    fun `an Urdu reminder uses the Urdu voice, or says You have a reminder without one`() {
        val title = "کتاب خریدنی ہے"
        assertEquals(
            listOf(Utterance("Reminder:", SpeechTexts.ENGLISH), Utterance(title, SpeechTexts.URDU)),
            SpeechTexts.taskReminder(title, hasUrduVoice = true),
        )
        assertEquals(listOf(Utterance("You have a reminder", SpeechTexts.ENGLISH)), SpeechTexts.taskReminder(title, hasUrduVoice = false))
        assertEquals(listOf(Utterance("You have a reminder", SpeechTexts.ENGLISH)), SpeechTexts.taskReminder("दूध लाना", hasUrduVoice = true))
    }

    @Test
    fun `the summary says the counts like its notification`() {
        assertEquals("5 tasks today, 2 of them overdue.", SpeechTexts.summaryCounts(overdue = 2, dueToday = 3))
        assertEquals("2 tasks today, 1 of them overdue.", SpeechTexts.summaryCounts(overdue = 1, dueToday = 1))
        assertEquals("3 overdue tasks.", SpeechTexts.summaryCounts(overdue = 3, dueToday = 0))
        assertEquals("1 overdue task.", SpeechTexts.summaryCounts(overdue = 1, dueToday = 0))
        assertEquals("4 tasks today.", SpeechTexts.summaryCounts(overdue = 0, dueToday = 4))
        assertEquals("1 task today.", SpeechTexts.summaryCounts(overdue = 0, dueToday = 1))
        assertEquals(
            listOf(Utterance("5 tasks today, 2 of them overdue. Good luck!", SpeechTexts.ENGLISH)),
            SpeechTexts.summary(2, 3, "Good luck!"),
        )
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
