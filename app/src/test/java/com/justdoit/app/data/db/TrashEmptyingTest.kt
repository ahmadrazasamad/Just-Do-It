package com.justdoit.app.data.db

import com.justdoit.app.data.PurgeCounts
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Permanently deleting Trash items: automatic (after 30 days) and "Empty Trash now". */
@RunWith(RobolectricTestRunner::class)
class TrashEmptyingTest : DbTestBase() {

    @Test
    fun `deletes only items trashed more than 30 days ago`() = runBlocking {
        val old = repo.addTask(draft(title = "old"))
        val recent = repo.addTask(draft(title = "recent"))
        repo.trashTasks(listOf(old.id))
        time.advanceDays(2)
        repo.trashTasks(listOf(recent.id))
        time.advanceDays(29) // old: 31 days in Trash, recent: 29 days

        assertEquals(PurgeCounts(tasks = 1, completedTasks = 0, lists = 0), repo.countTrashedBefore(repo.trashExpiryCutoff()))
        assertEquals(PurgeCounts(tasks = 1, completedTasks = 0, lists = 0), repo.deleteExpiredTrash())
        assertNull(repo.getTask(old.id))
        assertNotNull(repo.getTask(recent.id))
    }

    @Test
    fun `never touches active or completed tasks, however old`() = runBlocking {
        val active = repo.addTask(draft(title = "active", date = "2020-01-01"))
        val completed = repo.addTask(draft(title = "completed", date = "2020-01-01"))
        repo.completeTask(completed.id)
        time.advanceDays(3650)

        assertEquals(PurgeCounts(0, 0, 0), repo.deleteExpiredTrash())
        assertEquals(PurgeCounts(0, 0, 0), repo.emptyTrash())
        assertNotNull(repo.getTask(active.id))
        assertTrue(repo.getTask(completed.id)!!.isCompleted)
        assertEquals(6, repo.getLists().size)
    }

    @Test
    fun `restoring and deleting again starts the count over`() = runBlocking {
        val task = repo.addTask(draft())
        repo.trashTasks(listOf(task.id))
        time.advanceDays(20)
        repo.restoreTasks(listOf(task.id))
        repo.trashTasks(listOf(task.id))
        time.advanceDays(20) // 40 days since the first delete, 20 since the second
        repo.deleteExpiredTrash()
        assertNotNull(repo.getTask(task.id))
        time.advanceDays(11)
        repo.deleteExpiredTrash()
        assertNull(repo.getTask(task.id))
    }

    @Test
    fun `a deleted list goes with its tasks once they have all gone`() = runBlocking {
        val a = repo.addTask(draft(list = "Work"))
        val b = repo.addTask(draft(list = "Work"))
        repo.completeTask(b.id)
        val workId = list("Work").id
        repo.trashList(workId)
        time.advanceDays(31)

        assertEquals(PurgeCounts(tasks = 2, completedTasks = 1, lists = 1), repo.countTrashedBefore(repo.trashExpiryCutoff()))
        assertEquals(PurgeCounts(tasks = 2, completedTasks = 1, lists = 1), repo.deleteExpiredTrash())
        assertNull(repo.getTask(a.id))
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM lists WHERE id = $workId"))
    }

    @Test
    fun `keeps a deleted list while any of its tasks remain`() = runBlocking {
        val task = repo.addTask(draft(list = "Work"))
        val workId = list("Work").id
        repo.trashList(workId)
        // The task went to Trash 20 days after its list (as after an import of such a backup).
        val taskTrashedAt = time.now + 20L * 24 * 60 * 60 * 1000
        sql.execSQL("UPDATE tasks SET trashed_at = $taskTrashedAt WHERE id = ${task.id}")

        time.advanceDays(31) // the list has expired, the task hasn't
        assertEquals(PurgeCounts(0, 0, 0), repo.countTrashedBefore(repo.trashExpiryCutoff()))
        assertEquals(PurgeCounts(0, 0, 0), repo.deleteExpiredTrash())
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM lists WHERE id = $workId"))
        assertNotNull(repo.getTask(task.id))

        time.advanceDays(20) // now the task has expired too: task first, then the list
        assertEquals(PurgeCounts(1, 0, 1), repo.deleteExpiredTrash())
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM lists WHERE id = $workId"))
    }

    @Test
    fun `empty Trash now removes everything in Trash and nothing else`() = runBlocking {
        val keep = repo.addTask(draft(title = "keep"))
        val done = repo.addTask(draft(title = "done"))
        repo.completeTask(done.id)
        val gone = repo.addTask(draft(title = "gone"))
        val goneDone = repo.addTask(draft(title = "gone done"))
        repo.completeTask(goneDone.id)
        repo.trashTasks(listOf(gone.id, goneDone.id))
        repo.addTask(draft(list = "Shopping"))
        repo.trashList(list("Shopping").id)

        assertEquals(PurgeCounts(tasks = 3, completedTasks = 1, lists = 1), repo.emptyTrash())
        assertNotNull(repo.getTask(keep.id))
        assertNotNull(repo.getTask(done.id))
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM tasks WHERE trashed_at IS NOT NULL"))
        assertEquals(listOf("Default", "Education", "Personal", "Wishlist", "Work"), repo.getLists().map { it.name })
    }
}
