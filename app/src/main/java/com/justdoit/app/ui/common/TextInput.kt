package com.justdoit.app.ui.common

import com.justdoit.app.data.TextRules

/**
 * Keeps typed or pasted text within [max] visible characters (counted after trimming, like
 * everywhere else), so the field simply stops growing at the limit.
 */
fun limitInput(input: String, max: Int): String {
    if (TextRules.visibleLength(TextRules.clean(input)) <= max) return input
    val leading = TextRules.visibleLength(input.takeWhile { it.isWhitespace() })
    return TextRules.takeVisible(input, max + leading)
}

/** The live counter text, e.g. "12/255". */
fun counterText(input: String, max: Int): String = "${TextRules.visibleLength(TextRules.clean(input))}/$max"
