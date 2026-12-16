package com.justdoit.app.ui.common

import java.util.Locale

/**
 * A number with thousands separators, as everywhere in the app: "12,000".
 */
fun number(n: Int): String = String.format(Locale.getDefault(), "%,d", n)

/**
 * A count with its noun, singular or plural, and thousands separators: "1 task", "2 tasks",
 * "12,000 tasks", "1 deleted task". The one helper for every count the app shows or says.
 */
fun countOf(n: Int, singular: String, plural: String = singular + "s"): String =
    "${number(n)} ${if (n == 1) singular else plural}"

/**
 * Several counts of one thing, naming only those that aren't 0; the last one carries the noun,
 * singular or plural by its own count: "2 active and 1 completed task", "3 completed tasks",
 * "1 active, 2 completed and 4 deleted tasks". With an empty [noun]: "2 active and 3 completed".
 * When every count is 0: "0 tasks".
 */
fun countsOf(counts: List<Pair<Int, String>>, noun: String, plural: String = if (noun.isEmpty()) "" else noun + "s"): String {
    val shown = counts.filter { it.first != 0 }
    if (shown.isEmpty()) return countOf(0, noun, plural).trim()
    val (n, kind) = shown.last()
    val last = countOf(n, "$kind $noun".trim(), "$kind $plural".trim())
    val rest = shown.dropLast(1).map { (count, label) -> "${number(count)} $label" }
    return if (rest.isEmpty()) last else rest.joinToString(", ") + " and " + last
}
