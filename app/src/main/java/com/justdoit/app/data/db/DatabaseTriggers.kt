package com.justdoit.app.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import com.justdoit.app.data.TextRules

/**
 * Triggers that live outside Room's schema, so Room doesn't manage them: they're (re)created
 * every time the database opens. A future migration that rebuilds a table (which drops its
 * triggers) can therefore never lose them silently.
 *
 * - **Change counter:** every insert, update or delete of a list or task increases
 *   `change_counter.value`, so the daily backup can skip a day when nothing changed.
 * - **Safety net:** catches bugs only. The exact rules are checked in Kotlin (see TextRules and
 *   the repository) before anything is saved; these triggers never refuse anything those rules
 *   accept (the length caps here are the same hard caps TextRules also checks).
 */
object DatabaseTriggers {

    /** Characters SQLite's trim() removes for the "blank" check: space, tab, line feed, return. */
    private const val BLANK_CHARS = "' ' || char(9) || char(10) || char(13)"

    private const val TASK_RULES = """
        SELECT CASE
            WHEN trim(NEW.title, $BLANK_CHARS) = '' THEN RAISE(ABORT, 'JustDoIt: blank task title')
            WHEN length(NEW.title) > ${TextRules.TITLE_HARD_CAP} THEN RAISE(ABORT, 'JustDoIt: task title too long')
            WHEN NEW.note IS NOT NULL AND trim(NEW.note, $BLANK_CHARS) = '' THEN RAISE(ABORT, 'JustDoIt: blank note must be NULL')
            WHEN length(NEW.note) > ${TextRules.NOTE_HARD_CAP} THEN RAISE(ABORT, 'JustDoIt: note too long')
            WHEN NEW.due_date NOT GLOB '[0-9][0-9][0-9][0-9]-[0-1][0-9]-[0-3][0-9]' THEN RAISE(ABORT, 'JustDoIt: bad due date')
            WHEN NEW.due_time NOT GLOB '[0-2][0-9]:[0-5][0-9]' THEN RAISE(ABORT, 'JustDoIt: bad due time')
            WHEN NEW.repeat_type NOT IN ('NONE', 'DAILY', 'WEEKLY', 'MONTHLY', 'YEARLY') THEN RAISE(ABORT, 'JustDoIt: bad repeat type')
            WHEN NEW.repeat_if_missed NOT IN ('SKIP', 'CATCH_UP') THEN RAISE(ABORT, 'JustDoIt: bad repeat_if_missed')
            WHEN NEW.repeat_interval < 1 THEN RAISE(ABORT, 'JustDoIt: repeat interval below 1')
            WHEN NEW.repeat_weekdays < 0 OR NEW.repeat_weekdays > 127 THEN RAISE(ABORT, 'JustDoIt: bad weekdays')
            WHEN NEW.repeat_type = 'WEEKLY' AND NEW.repeat_weekdays = 0 THEN RAISE(ABORT, 'JustDoIt: weekly repeat without days')
            WHEN (NEW.trashed_at IS NULL) <> (NEW.trash_batch IS NULL) THEN RAISE(ABORT, 'JustDoIt: trashed_at and trash_batch must be set together')
        END;
    """

    private const val LIST_RULES = """
        SELECT CASE
            WHEN trim(NEW.name, $BLANK_CHARS) = '' THEN RAISE(ABORT, 'JustDoIt: blank list name')
            WHEN length(NEW.name) > ${TextRules.LIST_NAME_HARD_CAP} THEN RAISE(ABORT, 'JustDoIt: list name too long')
            WHEN NEW.trashed_at IS NULL AND EXISTS (
                SELECT 1 FROM lists
                WHERE trashed_at IS NULL AND id IS NOT NEW.id AND lower(name) = lower(NEW.name)
            ) THEN RAISE(ABORT, 'JustDoIt: duplicate list name')
            WHEN NEW.is_default = 1 AND EXISTS (
                SELECT 1 FROM lists WHERE is_default = 1 AND id IS NOT NEW.id
            ) THEN RAISE(ABORT, 'JustDoIt: second default list')
            WHEN NEW.is_default = 1 AND NEW.trashed_at IS NOT NULL THEN RAISE(ABORT, 'JustDoIt: default list cannot go to Trash')
            WHEN (NEW.trashed_at IS NULL) <> (NEW.trash_batch IS NULL) THEN RAISE(ABORT, 'JustDoIt: trashed_at and trash_batch must be set together')
        END;
    """

    private const val BUMP_COUNTER = "UPDATE change_counter SET value = value + 1 WHERE id = 1;"

    /** Every trigger by name, with its full CREATE statement. */
    val ALL: Map<String, String> = buildMap {
        put("jdi_tasks_check_insert", "CREATE TRIGGER jdi_tasks_check_insert BEFORE INSERT ON tasks BEGIN $TASK_RULES END")
        put("jdi_tasks_check_update", "CREATE TRIGGER jdi_tasks_check_update BEFORE UPDATE ON tasks BEGIN $TASK_RULES END")
        put("jdi_lists_check_insert", "CREATE TRIGGER jdi_lists_check_insert BEFORE INSERT ON lists BEGIN $LIST_RULES END")
        put("jdi_lists_check_update", "CREATE TRIGGER jdi_lists_check_update BEFORE UPDATE ON lists BEGIN $LIST_RULES END")
        put(
            "jdi_lists_keep_default",
            """CREATE TRIGGER jdi_lists_keep_default BEFORE DELETE ON lists WHEN OLD.is_default = 1
               BEGIN SELECT RAISE(ABORT, 'JustDoIt: the default list cannot be deleted'); END""",
        )
        for (table in listOf("lists", "tasks")) {
            for (event in listOf("INSERT", "UPDATE", "DELETE")) {
                val name = "jdi_${table}_count_${event.lowercase()}"
                put(name, "CREATE TRIGGER $name AFTER $event ON $table BEGIN $BUMP_COUNTER END")
            }
        }
    }

    /**
     * Drops and re-creates every trigger, so they always match this version of the app, and
     * makes sure the change counter's single row exists. Runs in one transaction.
     */
    fun install(db: SupportSQLiteDatabase) {
        db.beginTransaction()
        try {
            db.execSQL("INSERT OR IGNORE INTO change_counter (id, value) VALUES (1, 0)")
            for ((name, sql) in ALL) {
                db.execSQL("DROP TRIGGER IF EXISTS $name")
                db.execSQL(sql)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
