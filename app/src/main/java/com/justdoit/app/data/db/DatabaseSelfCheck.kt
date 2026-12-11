package com.justdoit.app.data.db

import android.database.SQLException
import com.justdoit.app.data.SearchQuery
import com.justdoit.app.data.TextRules

/**
 * TEMPORARY (Phase 3 only, removed with the placeholder screen in Phase 4): checks the database
 * rules on the phone's own SQLite. Every test write happens inside a transaction that's always
 * rolled back, so nothing is saved and the change counter stays the same.
 */
class DatabaseSelfCheck(private val database: JustDoItDatabase) {

    data class Line(val ok: Boolean, val text: String)

    fun run(): List<Line> {
        val db = database.openHelper.writableDatabase
        val out = mutableListOf<Line>()
        fun check(ok: Boolean, text: String) { out += Line(ok, text) }
        fun long(sql: String): Long = db.query(sql).use { it.moveToFirst(); it.getLong(0) }
        fun refused(sql: String): Boolean = try { db.execSQL(sql); false } catch (_: SQLException) { true }

        val lists = db.query("SELECT name, is_default FROM lists WHERE trashed_at IS NULL ORDER BY sort_order, id").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0) + if (c.getInt(1) == 1) " ★" else "") }
        }
        check(true, "Lists: ${lists.joinToString(", ")}")
        check(true, "Tasks saved: ${long("SELECT COUNT(*) FROM tasks")} · change counter: ${long("SELECT value FROM change_counter WHERE id = 1")}")
        check(true, "Database version ${db.version}, SQLite ${db.query("SELECT sqlite_version()").use { it.moveToFirst(); it.getString(0) }}")
        val triggers = long("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'jdi_%'")
        check(triggers == DatabaseTriggers.ALL.size.toLong(), "Safety and counter triggers: $triggers of ${DatabaseTriggers.ALL.size}")

        val counterBefore = long("SELECT value FROM change_counter WHERE id = 1")
        db.beginTransaction()
        try {
            val listId = long("SELECT id FROM lists WHERE is_default = 1")
            val otherListId = long("SELECT COALESCE(MIN(id), -1) FROM lists WHERE is_default = 0")
            fun insertTask(title: String, list: Long = listId) = db.execSQL(
                "INSERT INTO tasks (uid, list_id, title, due_date, due_time, repeat_type, repeat_interval, repeat_weekdays, repeat_if_missed, created_at, updated_at, sort_order) " +
                    "VALUES (lower(hex(randomblob(16))), $list, $title, '2026-12-11', '09:00', 'NONE', 1, 0, 'SKIP', 0, 0, 0)",
            )
            insertTask("'Buying milk'")
            insertTask("'Rebuy the ticket'")
            insertTask("'دودھ خریدنا'")
            insertTask("'Meet at the Café'")

            check(refused("UPDATE tasks SET list_id = -5"), "Foreign keys on: a task can't point to a missing list")
            if (otherListId > 0) {
                insertTask("'Kept'", otherListId)
                check(refused("DELETE FROM lists WHERE id = $otherListId"), "A list with tasks can't be removed")
            }
            check(refused("DELETE FROM lists WHERE id = $listId"), "The default list can't be removed")
            check(refused("UPDATE tasks SET title = '   ' || char(10)"), "Blank title refused")
            check(refused("INSERT INTO lists (uid, name, sort_order, is_default, created_at, updated_at) VALUES ('x', upper((SELECT name FROM lists WHERE id = $listId)), 99, 0, 0, 0)"), "Duplicate list name refused")

            fun matches(text: String) = long("SELECT COUNT(*) FROM tasks_fts WHERE tasks_fts MATCH '${SearchQuery.toMatch(text)!!.replace("'", "''")}'")
            check(matches("buy") == 1L, "Search \"buy\" finds \"Buying\", not \"Rebuy\" (${matches("buy")})")
            check(matches("cafe") == 1L, "Search \"cafe\" finds \"Café\" (${matches("cafe")})")
            check(matches("دودھ") == 1L, "Search finds Urdu text (${matches("دودھ")})")
        } finally {
            db.endTransaction() // never marked successful: everything above is rolled back
        }
        check(long("SELECT value FROM change_counter WHERE id = 1") == counterBefore, "Test writes rolled back, nothing saved")
        check(TextRules.visibleLength("👨‍👩‍👧🇵🇰👍🏽") == 3, "Emoji count as 1 character each (${TextRules.visibleLength("👨‍👩‍👧🇵🇰👍🏽")} for 3)")
        return out
    }
}
