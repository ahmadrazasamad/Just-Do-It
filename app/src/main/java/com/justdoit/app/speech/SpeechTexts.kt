package com.justdoit.app.speech

import java.util.Locale
import kotlin.random.Random

/** The writing system most of a text's letters use. */
enum class Script {
    LATIN,

    /** Urdu (and Arabic, Persian…): read with an Urdu voice. */
    ARABIC,

    /** Any other script (Devanagari, Chinese…): no voice is assumed for it. */
    OTHER,

    /** No letters at all (only digits, emoji, punctuation). */
    NONE,
}

/** One piece of speech, in one language. */
data class Utterance(val text: String, val locale: Locale)

/**
 * What the app says aloud. Pure functions, so the wording is tested without a phone.
 */
object SpeechTexts {
    val ENGLISH: Locale = Locale.US
    val URDU: Locale = Locale.forLanguageTag("ur-PK")

    const val GENERIC_REMINDER = "You have a reminder"

    /** The script most of [text]'s letters are written in (told from the letters; no library). */
    fun script(text: String): Script {
        var latin = 0
        var arabic = 0
        var other = 0
        var index = 0
        while (index < text.length) {
            val cp = text.codePointAt(index)
            index += Character.charCount(cp)
            if (!Character.isLetter(cp)) continue
            when (Character.UnicodeScript.of(cp)) {
                Character.UnicodeScript.LATIN -> latin++
                Character.UnicodeScript.ARABIC -> arabic++
                else -> other++
            }
        }
        return when {
            latin == 0 && arabic == 0 && other == 0 -> Script.NONE
            arabic >= latin && arabic >= other -> Script.ARABIC
            latin >= other -> Script.LATIN
            else -> Script.OTHER
        }
    }

    /**
     * A task's reminder: "Reminder: Turn off geyser". An Urdu title is read with the Urdu voice
     * if the phone has one; otherwise (and for scripts with no voice) it says "You have a
     * reminder" in English, and the notification shows the title.
     */
    fun taskReminder(title: String, hasUrduVoice: Boolean): List<Utterance> = when (script(title)) {
        Script.LATIN, Script.NONE -> listOf(Utterance("Reminder: $title", ENGLISH))
        Script.ARABIC ->
            if (hasUrduVoice) {
                listOf(Utterance("Reminder:", ENGLISH), Utterance(title, URDU))
            } else {
                listOf(Utterance(GENERIC_REMINDER, ENGLISH))
            }
        Script.OTHER -> listOf(Utterance(GENERIC_REMINDER, ENGLISH))
    }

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

    fun summary(overdue: Int, dueToday: Int, encouragement: String): List<Utterance> =
        listOf(Utterance("${summaryCounts(overdue, dueToday)} $encouragement", ENGLISH))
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
