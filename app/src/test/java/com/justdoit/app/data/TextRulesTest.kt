package com.justdoit.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TextRulesTest {

    @Test
    fun `trims ends and keeps inner spaces`() {
        assertEquals(TextCheck.Valid("Buy  milk"), TextRules.checkTitle("  \n\tBuy  milk \n "))
    }

    @Test
    fun `only spaces or line breaks is blank`() {
        assertEquals(TextCheck.Invalid(TextProblem.BLANK), TextRules.checkTitle("          "))
        assertEquals(TextCheck.Invalid(TextProblem.BLANK), TextRules.checkTitle("\n\t \r\n"))
        assertEquals(TextCheck.Invalid(TextProblem.BLANK), TextRules.checkListName(" "))
        assertEquals(TextCheck.Invalid(TextProblem.BLANK), TextRules.checkTitle(""))
    }

    @Test
    fun `blank note becomes no note`() {
        assertEquals(NoteCheck.Valid(null), TextRules.checkNote("   \n  "))
        assertEquals(NoteCheck.Valid(null), TextRules.checkNote(null))
        assertEquals(NoteCheck.Valid("a  b"), TextRules.checkNote("  a  b  "))
    }

    @Test
    fun `emoji and combined characters count as one`() {
        assertEquals(1, TextRules.visibleLength("👍"))
        assertEquals(1, TextRules.visibleLength("👍🏽"))
        assertEquals(1, TextRules.visibleLength("👨‍👩‍👧"))
        assertEquals(1, TextRules.visibleLength("🇵🇰"))
        assertEquals(1, TextRules.visibleLength("é")) // e + combining accent
        assertEquals(5, TextRules.visibleLength("سلام!"))
        assertEquals(0, TextRules.visibleLength(""))
    }

    @Test
    fun `limits count visible characters after trimming`() {
        assertEquals(TextCheck.Valid("a".repeat(150)), TextRules.checkTitle("  " + "a".repeat(150) + "  "))
        assertEquals(TextCheck.Invalid(TextProblem.TOO_LONG), TextRules.checkTitle("a".repeat(151)))
        // 150 emoji are 150 characters, though Java counts 300+ chars for them.
        val emoji = "👨‍👩‍👧".repeat(150)
        assertEquals(TextCheck.Valid(emoji), TextRules.checkTitle(emoji))
        assertEquals(TextCheck.Invalid(TextProblem.TOO_LONG), TextRules.checkTitle(emoji + "x"))
        assertEquals(TextCheck.Valid("x".repeat(50)), TextRules.checkListName("x".repeat(50)))
        assertEquals(TextCheck.Invalid(TextProblem.TOO_LONG), TextRules.checkListName("x".repeat(51)))
        assertEquals(NoteCheck.Valid("n".repeat(255)), TextRules.checkNote("n".repeat(255)))
        assertEquals(NoteCheck.TooLong, TextRules.checkNote("n".repeat(256)))
    }

    @Test
    fun `hard cap refuses text stuffed with invisible marks`() {
        val zalgo = "a" + "́".repeat(TextRules.TITLE_HARD_CAP) // one visible character
        assertEquals(1, TextRules.visibleLength(zalgo))
        assertEquals(TextCheck.Invalid(TextProblem.TOO_LONG), TextRules.checkTitle(zalgo))
    }

    @Test
    fun `name key ignores capitals with Unicode rules`() {
        assertEquals(TextRules.nameKey("Work"), TextRules.nameKey("WORK"))
        assertEquals(TextRules.nameKey("École"), TextRules.nameKey("école"))
        assertEquals(TextRules.nameKey("STRASSE"), TextRules.nameKey("straße"))
        assertEquals(TextRules.nameKey(" Work "), TextRules.nameKey("work"))
        assertNotEquals(TextRules.nameKey("Work"), TextRules.nameKey("Works"))
    }

    @Test
    fun `takeVisible never cuts an emoji`() {
        assertEquals("👨‍👩‍👧👍🏽", TextRules.takeVisible("👨‍👩‍👧👍🏽🇵🇰", 2))
        assertEquals("abc", TextRules.takeVisible("abc", 10))
    }

    @Test
    fun `only invisible characters is blank`() {
        for (invisible in listOf("\u200B", "\u200B\u200C\u200D", " \u2060 ", "\uFEFF", "\u00AD", "\u200D\n\u200B")) {
            assertEquals(invisible, TextCheck.Invalid(TextProblem.BLANK), TextRules.checkTitle(invisible))
            assertEquals(invisible, TextCheck.Invalid(TextProblem.BLANK), TextRules.checkListName(invisible))
        }
    }

    @Test
    fun `a joiner inside real emoji or text is fine`() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67" // 👨‍👩‍👧
        assertEquals(TextCheck.Valid(family), TextRules.checkTitle(family))
        assertEquals(TextCheck.Valid("Pay\u200Bbill"), TextRules.checkTitle("Pay\u200Bbill"))
        assertEquals(TextCheck.Valid("\u200BShop"), TextRules.checkListName("\u200BShop"))
    }
}
