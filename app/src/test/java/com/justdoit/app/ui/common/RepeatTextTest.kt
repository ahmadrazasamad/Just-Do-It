package com.justdoit.app.ui.common

import com.justdoit.app.data.Weekdays
import com.justdoit.app.data.db.entity.RepeatType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale

class RepeatTextTest {

    private val friday = LocalDate.of(2026, 12, 11)
    private fun describe(choice: RepeatChoice, due: LocalDate = friday) = RepeatText.describe(choice, due, Locale.US)

    @Test
    fun descriptions() {
        assertEquals("Doesn't repeat", describe(RepeatChoice()))
        assertEquals("Every day", describe(RepeatChoice(RepeatType.DAILY)))
        assertEquals("Every 3 days", describe(RepeatChoice(RepeatType.DAILY, interval = 3)))
        assertEquals(
            "Every 2 weeks on Mon, Fri",
            describe(RepeatChoice(RepeatType.WEEKLY, 2, Weekdays.of(DayOfWeek.FRIDAY, DayOfWeek.MONDAY))),
        )
        assertEquals("Every week on every day", describe(RepeatChoice(RepeatType.WEEKLY, 1, Weekdays.ALL)))
        assertEquals("Every month on the 11th", describe(RepeatChoice(RepeatType.MONTHLY)))
        assertEquals("Every 3 months on the 31st (or the last day)", describe(RepeatChoice(RepeatType.MONTHLY, 3), LocalDate.of(2026, 1, 31)))
        assertEquals("Every year on 11 Dec", describe(RepeatChoice(RepeatType.YEARLY)))
        assertEquals("Every year on 29 Feb (28 Feb in other years)", describe(RepeatChoice(RepeatType.YEARLY), LocalDate.of(2028, 2, 29)))
    }

    @Test
    fun ordinals() {
        assertEquals(
            listOf("1st", "2nd", "3rd", "4th", "11th", "12th", "13th", "21st", "22nd", "23rd", "31st"),
            listOf(1, 2, 3, 4, 11, 12, 13, 21, 22, 23, 31).map(RepeatText::ordinal),
        )
    }

    @Test
    fun problems() {
        assertNull(RepeatChoice().problem)
        assertNull(RepeatChoice(RepeatType.WEEKLY, weekdays = Weekdays.of(DayOfWeek.MONDAY)).problem)
        assertEquals("Pick at least one day", RepeatChoice(RepeatType.WEEKLY).problem)
        assertEquals("Pick a number from 1 to 999", RepeatChoice(RepeatType.DAILY, interval = 0).problem)
        assertEquals("Pick a number from 1 to 999", RepeatChoice(RepeatType.MONTHLY, interval = 1000).problem)
    }
}
