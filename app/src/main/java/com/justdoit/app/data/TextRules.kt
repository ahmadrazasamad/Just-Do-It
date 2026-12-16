package com.justdoit.app.data

import java.text.BreakIterator
import java.util.Locale

/**
 * The text rules for titles, notes and list names. The UI (Save button, character counter) and
 * the repository use these same functions, so nothing the UI accepts is ever refused on saving.
 *
 * - Leading and trailing spaces and line breaks are trimmed; spaces inside are kept.
 * - Limits count characters as you see them: an emoji (even 👨‍👩‍👧 or 🇵🇰) counts as 1.
 * - Each field also has a hard cap in raw characters (code points), 20 times its limit. Only text
 *   stuffed with invisible combining marks can reach it; the database's safety net uses the
 *   same cap, so the two always agree.
 */
object TextRules {
    const val TITLE_MAX = 150
    const val NOTE_MAX = 255
    const val LIST_NAME_MAX = 50

    const val TITLE_HARD_CAP = TITLE_MAX * 20
    const val NOTE_HARD_CAP = NOTE_MAX * 20
    const val LIST_NAME_HARD_CAP = LIST_NAME_MAX * 20

    /** Removes leading and trailing whitespace (spaces, tabs, line breaks, no-break spaces). */
    fun clean(text: String): String = text.trim()

    /** Characters as you see them (grapheme clusters). */
    fun visibleLength(text: String): Int {
        if (text.isEmpty()) return 0
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT)
        breaks.setText(text)
        var count = 0
        while (breaks.next() != BreakIterator.DONE) count++
        return count
    }

    /** The first [max] visible characters of [text]. */
    fun takeVisible(text: String, max: Int): String {
        val breaks = BreakIterator.getCharacterInstance(Locale.ROOT)
        breaks.setText(text)
        var end = 0
        repeat(max) {
            val next = breaks.next()
            if (next == BreakIterator.DONE) return text
            end = next
        }
        return text.substring(0, end)
    }

    /**
     * Whether [text] shows nothing: only whitespace and invisible format characters (zero-width
     * space, zero-width joiner and non-joiner, word joiner, byte-order mark, soft hyphen…). A
     * joiner inside a real emoji (👨‍👩‍👧) doesn't make it blank: the emoji's other characters show.
     */
    fun isBlank(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            index += Character.charCount(cp)
            val invisible = Character.isWhitespace(cp) || Character.isSpaceChar(cp) || Character.getType(cp) == Character.FORMAT.toInt()
            if (!invisible) return false
        }
        return true
    }

    /** Checks a required text (title or list name). Returns the cleaned text or why it's refused. */
    fun checkRequired(text: String, max: Int, hardCap: Int): TextCheck {
        val cleaned = clean(text)
        return when {
            isBlank(cleaned) -> TextCheck.Invalid(TextProblem.BLANK)
            visibleLength(cleaned) > max -> TextCheck.Invalid(TextProblem.TOO_LONG)
            cleaned.codePointCount(0, cleaned.length) > hardCap -> TextCheck.Invalid(TextProblem.TOO_LONG)
            else -> TextCheck.Valid(cleaned)
        }
    }

    fun checkTitle(text: String): TextCheck = checkRequired(text, TITLE_MAX, TITLE_HARD_CAP)

    fun checkListName(text: String): TextCheck = checkRequired(text, LIST_NAME_MAX, LIST_NAME_HARD_CAP)

    /** Checks a note. A note that's empty or only whitespace becomes "no note" (null). */
    fun checkNote(text: String?): NoteCheck {
        val cleaned = text?.let(::clean).orEmpty()
        return when {
            cleaned.isEmpty() -> NoteCheck.Valid(null)
            visibleLength(cleaned) > NOTE_MAX -> NoteCheck.TooLong
            cleaned.codePointCount(0, cleaned.length) > NOTE_HARD_CAP -> NoteCheck.TooLong
            else -> NoteCheck.Valid(cleaned)
        }
    }

    /**
     * The key for "same name ignoring capitals", with full Unicode case rules
     * ("STRASSE" = "straße", "ÉCOLE" = "école").
     */
    fun nameKey(name: String): String = clean(name).uppercase(Locale.ROOT).lowercase(Locale.ROOT)
}

enum class TextProblem { BLANK, TOO_LONG }

sealed interface TextCheck {
    data class Valid(val text: String) : TextCheck
    data class Invalid(val problem: TextProblem) : TextCheck
}

sealed interface NoteCheck {
    data class Valid(val note: String?) : NoteCheck
    data object TooLong : NoteCheck
}
