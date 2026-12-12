package com.justdoit.app.ui.common

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import java.text.Normalizer

/**
 * Finds what to highlight in search results. Matches the way search does: each typed word
 * matches the start of a word ("buy" marks "Buy" in "Buying", not in "rebuy"), ignoring
 * capitals and accents.
 */
object Highlight {

    /** The parts of [text] to highlight for what was typed in [query], merged and in order. */
    fun ranges(text: String, query: String): List<IntRange> {
        val words = words(query)
        if (words.isEmpty() || text.isEmpty()) return emptyList()
        val folded = text.map(::fold)
        val found = mutableListOf<IntRange>()
        for (start in folded.indices) {
            if (!isWordChar(text[start]) || (start > 0 && isWordChar(text[start - 1]))) continue
            for (word in words) {
                if (start + word.size > text.length) continue
                if (word.indices.all { folded[start + it] == word[it] }) found += start until start + word.size
            }
        }
        return merge(found)
    }

    /** [text] with [ranges] in [style]. */
    fun annotate(text: String, ranges: List<IntRange>, style: SpanStyle): AnnotatedString = buildAnnotatedString {
        append(text)
        ranges.forEach { addStyle(style, it.first, it.last + 1) }
    }

    /**
     * A short piece of [text] around its first highlight, for a note under a search result:
     * "…the bill for the internet…". Returns the snippet and its highlights.
     */
    fun snippet(text: String, ranges: List<IntRange>, before: Int = 24): Pair<String, List<IntRange>> {
        val oneLine = text.replace('\n', ' ')
        val first = ranges.firstOrNull()?.first ?: return oneLine to ranges
        if (first <= before) return oneLine to ranges
        // Start at a word boundary, a little before the first match.
        var cut = first - before
        while (cut < first && isWordChar(oneLine[cut - 1])) cut++
        val prefix = "…"
        val shift = cut - prefix.length
        return (prefix + oneLine.substring(cut)) to ranges.map { (it.first - shift)..(it.last - shift) }
    }

    /** The typed words, folded. Word characters are letters, digits and marks (as in Urdu). */
    private fun words(query: String): List<List<Char>> =
        query.split { !isWordChar(it) }.filter { it.isNotEmpty() }.map { word -> word.map(::fold) }.distinct()

    private inline fun String.split(isSeparator: (Char) -> Boolean): List<String> {
        val parts = mutableListOf<String>()
        val current = StringBuilder()
        for (c in this) {
            if (isSeparator(c)) {
                parts += current.toString()
                current.clear()
            } else {
                current.append(c)
            }
        }
        parts += current.toString()
        return parts
    }

    private fun isWordChar(c: Char): Boolean = c.isLetterOrDigit() || Character.getType(c).let {
        it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
    }

    /** Lower case without accents ("É" → "e"), one character for one, so positions stay. */
    private fun fold(c: Char): Char {
        val lower = c.lowercaseChar()
        val base = Normalizer.normalize(lower.toString(), Normalizer.Form.NFD)
            .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
        return if (base.length == 1) base[0] else lower
    }

    private fun merge(ranges: List<IntRange>): List<IntRange> {
        val merged = mutableListOf<IntRange>()
        ranges.sortedBy { it.first }.forEach { range ->
            val last = merged.lastOrNull()
            if (last != null && range.first <= last.last + 1) {
                merged[merged.size - 1] = last.first..maxOf(last.last, range.last)
            } else {
                merged += range
            }
        }
        return merged
    }
}
