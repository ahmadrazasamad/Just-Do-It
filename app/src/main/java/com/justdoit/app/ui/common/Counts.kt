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
