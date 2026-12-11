package com.justdoit.app.data

/** The status filter next to the search box. */
enum class SearchStatus {
    /** Active + completed. Trashed tasks appear only with [TRASH]. */
    ALL,
    ACTIVE,
    COMPLETED,
    TRASH,
}

/** Turns what's typed in the search box into an FTS4 query. */
object SearchQuery {

    /**
     * Every word must match the start of a word in the title or note ("buy" finds "buying",
     * not "rebuy"). Returns null when nothing searchable was typed (then only the filters apply).
     *
     * Each word is quoted, so characters with a meaning in FTS syntax (`-`, `*`, `OR`, `NEAR`,
     * brackets) are taken literally. Inside the quotes the tokenizer still splits the word, so
     * "e-mail" becomes the phrase "e mail*".
     */
    fun toMatch(input: String): String? {
        val words = input
            .split(Regex("\\s+"))
            .map { it.replace("\"", "").trim('*') }
            .filter { word -> word.any { it.isLetterOrDigit() } }
        if (words.isEmpty()) return null
        return words.joinToString(" ") { "\"$it*\"" }
    }
}
