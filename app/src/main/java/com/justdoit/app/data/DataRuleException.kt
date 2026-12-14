package com.justdoit.app.data

/** Why the repository refused a change. The UI checks the same rules first, so it shows a hint instead. */
enum class DataRule {
    BLANK_TITLE,
    TITLE_TOO_LONG,
    NOTE_TOO_LONG,
    BLANK_LIST_NAME,
    LIST_NAME_TOO_LONG,
    LIST_NAME_TAKEN,
    LIST_NOT_FOUND,
    LIST_IN_TRASH,
    DEFAULT_LIST_CANNOT_BE_DELETED,
    TASK_NOT_FOUND,
    TASK_IN_TRASH,
    BAD_REPEAT_INTERVAL,
    WEEKLY_NEEDS_DAYS,
}

class DataRuleException(val rule: DataRule) : IllegalArgumentException("Refused: $rule")

/**
 * A plain sentence for a refused change, for a snackbar. Most of these only show up when
 * something changed in the meantime, e.g. the task's list was deleted from another screen.
 */
fun DataRule.userMessage(): String = when (this) {
    DataRule.BLANK_TITLE -> "Type a title"
    DataRule.TITLE_TOO_LONG -> "A title can be up to ${TextRules.TITLE_MAX} characters"
    DataRule.NOTE_TOO_LONG -> "A note can be up to ${TextRules.NOTE_MAX} characters"
    DataRule.BLANK_LIST_NAME -> "Type a name"
    DataRule.LIST_NAME_TOO_LONG -> "A list name can be up to ${TextRules.LIST_NAME_MAX} characters"
    DataRule.LIST_NAME_TAKEN -> "There's already a list with that name"
    DataRule.LIST_NOT_FOUND -> "That list no longer exists. Pick another list"
    DataRule.LIST_IN_TRASH -> "That list is in Trash. Restore it or pick another list"
    DataRule.DEFAULT_LIST_CANNOT_BE_DELETED -> "Make another list the default first"
    DataRule.TASK_NOT_FOUND -> "That task no longer exists"
    DataRule.TASK_IN_TRASH -> "That task is in Trash. Restore it first"
    DataRule.BAD_REPEAT_INTERVAL -> "Choose how often it repeats (1 or more)"
    DataRule.WEEKLY_NEEDS_DAYS -> "Pick at least one day for a weekly repeat"
}
