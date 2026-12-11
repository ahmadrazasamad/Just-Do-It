package com.justdoit.app.data.db

import android.database.sqlite.SQLiteConstraintException
import android.database.sqlite.SQLiteException
import com.justdoit.app.data.SearchStatus
import com.justdoit.app.data.db.entity.TaskEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The database itself: starting lists, triggers, foreign keys, safety net and search. */
@RunWith(RobolectricTestRunner::class)
class DatabaseTest : DbTestBase() {

    private fun assertRefused(statement: String) {
        try {
            sql.execSQL(statement)
            fail("Should have been refused: $statement")
        } catch (_: SQLiteException) {
            // expected (SQLiteConstraintException is a subclass)
        }
    }

    private fun triggerNames(): Set<String> =
        sql.query("SELECT name FROM sqlite_master WHERE type = 'trigger'").use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }

    @Test
    fun `new database has the six starting lists in order with Default as default`() = runBlocking {
        val lists = repo.getLists()
        assertEquals(listOf("Default", "Education", "Personal", "Shopping", "Wishlist", "Work"), lists.map { it.name })
        assertEquals(listOf(0, 1, 2, 3, 4, 5), lists.map { it.sortOrder })
        assertEquals(listOf("Default"), lists.filter { it.isDefault }.map { it.name })
        assertEquals(6, lists.map { it.uid }.toSet().size)
    }

    @Test
    fun `all safety net and change counter triggers exist`() {
        assertTrue(triggerNames().containsAll(DatabaseTriggers.ALL.keys))
    }

    @Test
    fun `triggers are re-created on open when missing`() {
        DatabaseTriggers.ALL.keys.forEach { sql.execSQL("DROP TRIGGER $it") }
        assertTrue(triggerNames().intersect(DatabaseTriggers.ALL.keys).isEmpty())
        DatabaseTriggers.install(sql) // what every database open runs
        assertTrue(triggerNames().containsAll(DatabaseTriggers.ALL.keys))
    }

    @Test
    fun `change counter goes up on every change to lists and tasks`() = runBlocking {
        val start = repo.changeCounter()
        repo.createList("Garden")
        val afterList = repo.changeCounter()
        assertTrue(afterList > start)
        val task = repo.addTask(draft(list = "Garden"))
        val afterTask = repo.changeCounter()
        assertTrue(afterTask > afterList)
        repo.completeTask(task.id)
        assertTrue(repo.changeCounter() > afterTask)
        val beforeDelete = repo.changeCounter()
        repo.trashTasks(listOf(task.id))
        repo.emptyTrash()
        assertTrue(repo.changeCounter() > beforeDelete)
    }

    @Test
    fun `foreign keys are on - a list with tasks can't be removed`() = runBlocking {
        val task = repo.addTask(draft(list = "Work"))
        try {
            sql.execSQL("DELETE FROM lists WHERE id = ${task.listId}")
            fail("A list with tasks was deleted")
        } catch (_: SQLiteConstraintException) {
        }
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM tasks"))
        assertRefused("UPDATE tasks SET list_id = 9999 WHERE id = ${task.id}")
    }

    @Test
    fun `safety net refuses blank or broken tasks`() = runBlocking {
        val listId = list("Personal").id
        val insert = { title: String, extra: String ->
            "INSERT INTO tasks (uid, list_id, title, due_date, due_time, repeat_type, repeat_interval, repeat_weekdays, repeat_if_missed, created_at, updated_at, sort_order) " +
                "VALUES (lower(hex(randomblob(16))), $listId, $title, $extra, 0, 0, 0)"
        }
        assertRefused(insert("'   '", "'2026-12-11', '09:00', 'NONE', 1, 0, 'SKIP'"))
        assertRefused(insert("' ' || char(10) || char(9) || char(13)", "'2026-12-11', '09:00', 'NONE', 1, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'11/12/2026', '09:00', 'NONE', 1, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'2026-12-11', '9:00', 'NONE', 1, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'2026-12-11', '09:00', 'HOURLY', 1, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'2026-12-11', '09:00', 'DAILY', 0, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'2026-12-11', '09:00', 'WEEKLY', 1, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'2026-12-11', '09:00', 'NONE', 1, 0, 'MAYBE'"))
        assertRefused(insert("'ok'", "NULL, '09:00', 'NONE', 1, 0, 'SKIP'"))
        assertRefused(insert("'ok'", "'2026-12-11', NULL, 'NONE', 1, 0, 'SKIP'"))
        assertRefused(insert("'${"a".repeat(3001)}'", "'2026-12-11', '09:00', 'NONE', 1, 0, 'SKIP'"))
        // A correct row passes.
        sql.execSQL(insert("'ok'", "'2026-12-11', '09:00', 'NONE', 1, 0, 'SKIP'"))
        assertRefused("UPDATE tasks SET title = '  ' WHERE title = 'ok'")
        assertRefused("UPDATE tasks SET note = '   ' WHERE title = 'ok'")
        assertRefused("UPDATE tasks SET trashed_at = 1 WHERE title = 'ok'") // without a batch
    }

    @Test
    fun `safety net refuses blank or duplicate list names and protects the default`() = runBlocking {
        val newList = { name: String ->
            "INSERT INTO lists (uid, name, sort_order, is_default, created_at, updated_at) VALUES (lower(hex(randomblob(16))), $name, 9, 0, 0, 0)"
        }
        assertRefused(newList("'   '"))
        assertRefused(newList("'WORK'"))
        assertRefused("UPDATE lists SET is_default = 1 WHERE name = 'Work'") // a second default
        assertRefused("UPDATE lists SET trashed_at = 1, trash_batch = 'b' WHERE name = 'Default'")
        assertRefused("DELETE FROM lists WHERE name = 'Default'")
        // Allowed: the same name as a list in Trash.
        sql.execSQL("UPDATE lists SET trashed_at = 1, trash_batch = 'b' WHERE name = 'Work'")
        sql.execSQL(newList("'work'"))
    }

    @Test
    fun `search matches the start of words, Urdu and accents, with filters`() = runBlocking {
        val buying = repo.addTask(draft(title = "Buying groceries"))
        repo.addTask(draft(title = "Rebuy the ticket"))
        val urdu = repo.addTask(draft(title = "دودھ خریدنا", list = "Shopping"))
        val cafe = repo.addTask(draft(title = "Meet at the Café").copy(note = "near the station"))
        val done = repo.addTask(draft(title = "Buy stamps"))
        repo.completeTask(done.id)
        val trashed = repo.addTask(draft(title = "Buy a lamp"))
        repo.trashTasks(listOf(trashed.id))

        fun ids(list: List<TaskEntity>) = list.map { it.id }.toSet()

        assertEquals(setOf(buying.id, done.id), ids(repo.search("buy", SearchStatus.ALL)))
        assertEquals(setOf(buying.id), ids(repo.search("buy", SearchStatus.ACTIVE)))
        assertEquals(setOf(done.id), ids(repo.search("BUY", SearchStatus.COMPLETED)))
        assertEquals(setOf(trashed.id), ids(repo.search("buy", SearchStatus.TRASH)))
        assertEquals(setOf(urdu.id), ids(repo.search("دودھ", SearchStatus.ALL)))
        assertEquals(setOf(cafe.id), ids(repo.search("cafe", SearchStatus.ALL)))
        assertEquals(setOf(cafe.id), ids(repo.search("stat", SearchStatus.ALL))) // in the note
        assertEquals(setOf(urdu.id), ids(repo.search("", SearchStatus.ALL, listId = urdu.listId)))
        assertEquals(emptySet<Long>(), ids(repo.search("buy", SearchStatus.ALL, listId = urdu.listId)))
        // Empty box: the whole set for the filter.
        assertEquals(4, repo.search("  ", SearchStatus.ACTIVE).size)
        assertEquals(5, repo.search("", SearchStatus.ALL).size)
        assertEquals(1, repo.search("", SearchStatus.TRASH).size)
    }

    @Test
    fun `search follows edits`() = runBlocking {
        val task = repo.addTask(draft(title = "Old words"))
        repo.updateTask(task.id, draft(title = "Fresh title"))
        assertEquals(0, repo.search("old", SearchStatus.ALL).size)
        assertEquals(1, repo.search("fresh", SearchStatus.ALL).size)
    }
}
