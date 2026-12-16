package com.justdoit.app.speech

import java.util.Locale
import kotlin.random.Random

/**
 * What the app says aloud. Pure functions, so the wording is tested without a phone.
 * Everything is spoken in English.
 */
object SpeechTexts {
    val ENGLISH: Locale = Locale.US

    /** Said instead of a title that isn't written in Latin letters (the notification shows it). */
    const val GENERIC_REMINDER = "Reminder"

    /**
     * Whether [text] has any letter outside the Latin script (Urdu, Arabic, Devanagari, Chinese…).
     * Told from the letters themselves; digits, emoji and punctuation don't count.
     */
    fun hasNonLatinLetters(text: String): Boolean {
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            index += Character.charCount(cp)
            if (Character.isLetter(cp) && Character.UnicodeScript.of(cp) != Character.UnicodeScript.LATIN) return true
        }
        return false
    }

    /**
     * A task's reminder: "Reminder: Turn off geyser". A title with any letters of another script
     * is never read out: it says just "Reminder".
     */
    fun taskReminder(title: String): String =
        if (hasNonLatinLetters(title)) GENERIC_REMINDER else "Reminder: $title"

    /**
     * The daily summary's counts, like its notification title (overdue tasks count among
     * today's): "5 tasks today, 2 of them overdue." / "3 overdue tasks." / "1 task today."
     */
    fun summaryCounts(overdue: Int, dueToday: Int): String {
        fun tasks(n: Int) = if (n == 1) "1 task" else "$n tasks"
        return when {
            dueToday == 0 -> if (overdue == 1) "1 overdue task." else "$overdue overdue tasks."
            overdue == 0 -> "${tasks(dueToday)} today."
            else -> "${tasks(overdue + dueToday)} today, $overdue of them overdue."
        }
    }

    fun summary(overdue: Int, dueToday: Int, encouragement: String): String =
        "${summaryCounts(overdue, dueToday)} $encouragement"
}

/**
 * Short encouraging lines for the spoken daily summary, written for this app. Friendly, not
 * preachy, and fine at any time of day (the summary can be set for the evening).
 */
object Encouragements {
    val LINES = listOf(
        "Good luck!",
        "You've got this.",
        "One step at a time.",
        "Let's make it a good one.",
        "Small steps count.",
        "Start with the easiest one.",
        "You can do it.",
        "Keep it simple, keep it moving.",
        "Pick one and begin.",
        "Nice and steady.",
        "Let's get going.",
        "Make it count.",
        "Every tick feels good.",
        "Take a breath, then start.",
        "Finished beats perfect.",
        "Little by little.",
        "Go for it.",
        "One at a time, and they'll be gone.",
        "Focus on the next one.",
        "Steady progress wins.",
    )

    /** A random line's index, never [previous] (the one the last summary used). */
    fun pick(previous: Int, random: Random = Random.Default): Int {
        val choices = LINES.indices.filter { it != previous }
        return choices[random.nextInt(choices.size)]
    }
}
