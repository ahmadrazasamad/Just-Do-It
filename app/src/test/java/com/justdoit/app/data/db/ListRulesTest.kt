package com.justdoit.app.data.db

import com.justdoit.app.data.DataRule
import com.justdoit.app.data.DataRuleException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ListRulesTest : DbTestBase() {

    private suspend fun assertRule(rule: DataRule, block: suspend () -> Unit) {
        try {
            block()
            fail("Expected $rule")
        } catch (e: DataRuleException) {
            assertEquals(rule, e.rule)
        }
    }

    @Test
    fun `create trims the name and adds it at the end`() = runBlocking {
        val list = repo.createList("  Garden  ")
        assertEquals("Garden", list.name)
        assertEquals("Garden", repo.getLists().last().name)
        assertFalse(list.isDefault)
    }

    @Test
    fun `blank, too long and duplicate names are refused`() = runBlocking {
        assertRule(DataRule.BLANK_LIST_NAME) { repo.createList("     ") }
        assertRule(DataRule.LIST_NAME_TOO_LONG) { repo.createList("x".repeat(51)) }
        assertRule(DataRule.LIST_NAME_TAKEN) { repo.createList("work") }
        assertRule(DataRule.LIST_NAME_TAKEN) { repo.createList(" WORK ") }
        repo.createList("École")
        assertRule(DataRule.LIST_NAME_TAKEN) { repo.createList("ÉCOLE") }
        assertRule(DataRule.LIST_NAME_TAKEN) { repo.renameList(list("Work").id, "personal") }
        assertEquals("x".repeat(50), repo.createList("x".repeat(50)).name)
        assertEquals("🛒".repeat(50), repo.createList("🛒".repeat(50)).name)
    }

    @Test
    fun `renaming to the same name with other capitals is allowed`() = runBlocking {
        assertEquals("WORK", repo.renameList(list("Work").id, "WORK").name)
    }

    @Test
    fun `starting lists can be renamed and deleted except the default`() = runBlocking {
        repo.renameList(list("Default").id, "Inbox")
        assertEquals("Inbox", repo.getDefaultList()!!.name)
        assertRule(DataRule.DEFAULT_LIST_CANNOT_BE_DELETED) { repo.trashList(list("Inbox").id) }
        repo.setDefaultList(list("Work").id)
        assertEquals("Work", repo.getDefaultList()!!.name)
        assertEquals(1, repo.getLists().count { it.isDefault })
        repo.trashList(list("Inbox").id)
        assertFalse(repo.getLists().any { it.name == "Inbox" })
    }

    @Test
    fun `a deleted name can be used again, and the restored list becomes Name (2)`() = runBlocking {
        val oldWork = list("Work")
        val batch = repo.trashList(oldWork.id)
        val newWork = repo.createList("work")
        repo.restoreTrashBatch(batch)
        val names = repo.getLists().map { it.name }
        assertTrue(names.contains("work"))
        assertTrue(names.contains("Work (2)"))
        assertEquals("Work (2)", repo.getLists().first { it.id == oldWork.id }.name)
        assertEquals(newWork.id, list("work").id)
    }

    @Test
    fun `restored name stays within 50 characters`() = runBlocking {
        val long = "L".repeat(50)
        val first = repo.createList(long)
        val batch = repo.trashList(first.id)
        repo.createList(long)
        repo.restoreTrashBatch(batch)
        val restored = repo.getLists().first { it.id == first.id }.name
        assertEquals("L".repeat(46) + " (2)", restored)
    }

    @Test
    fun `deleting a list moves it and all its tasks to Trash as one batch`() = runBlocking {
        val active = repo.addTask(draft(list = "Work"))
        val done = repo.addTask(draft(list = "Work"))
        repo.completeTask(done.id)
        val earlier = repo.addTask(draft(list = "Work"))
        val earlierBatch = repo.trashTasks(listOf(earlier.id))
        val counts = repo.countTasksInList(list("Work").id)
        assertEquals(1, counts.active)
        assertEquals(1, counts.completed)

        val batch = repo.trashList(list("Work").id)
        assertEquals(batch, repo.getTask(active.id)!!.trashBatch)
        assertEquals(batch, repo.getTask(done.id)!!.trashBatch)
        assertEquals(earlierBatch, repo.getTask(earlier.id)!!.trashBatch)

        // "Restore list": the list and the tasks deleted with it; the earlier one stays in Trash.
        repo.restoreTrashBatch(batch)
        assertTrue(repo.getLists().any { it.name == "Work" })
        assertNull(repo.getTask(active.id)!!.trashedAt)
        assertNull(repo.getTask(done.id)!!.trashedAt)
        assertTrue(repo.getTask(done.id)!!.isCompleted)
        assertTrue(repo.getTask(earlier.id)!!.isTrashed)
    }

    @Test
    fun `restoring one task from a deleted list brings the list back`() = runBlocking {
        val a = repo.addTask(draft(list = "Work"))
        val b = repo.addTask(draft(list = "Work"))
        val workId = list("Work").id
        repo.trashList(workId)
        repo.restoreTasks(listOf(a.id))
        assertTrue(repo.getLists().any { it.id == workId })
        assertNull(repo.getTask(a.id)!!.trashedAt)
        assertTrue(repo.getTask(b.id)!!.isTrashed)
    }

    @Test
    fun `tasks can't be added to or moved into a list in Trash`() = runBlocking {
        val workId = list("Work").id
        val task = repo.addTask(draft(list = "Personal"))
        repo.trashList(workId)
        assertRule(DataRule.LIST_IN_TRASH) { repo.addTask(draft(list = "Personal").copy(listId = workId)) }
        assertRule(DataRule.LIST_IN_TRASH) { repo.moveTask(task.id, workId) }
    }

    @Test
    fun `reorder saves the new order`() = runBlocking {
        val ids = repo.getLists().map { it.id }.reversed()
        repo.reorderLists(ids)
        assertEquals(ids, repo.getLists().map { it.id })
    }
}
