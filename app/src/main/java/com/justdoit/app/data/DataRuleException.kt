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
