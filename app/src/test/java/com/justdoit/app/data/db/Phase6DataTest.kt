package com.justdoit.app.data.db

import androidx.paging.PagingSource
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.PurgeCounts
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.settings.SettingsStore
import com.justdoit.app.trash.TrashCleaner
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Phase 6 data: "Delete forever" in Trash, the automatic emptying setting, Completed pages. */
@RunWith(RobolectricTestRunner::class)
class Phase6DataTest : DbTestBase() {

    private val settings = SettingsStore(ApplicationProvider.getApplicationContext())

    @After
    fun resetSetting() = runBlocking { settings.setTrashAutoEmpty(true) }

    // ---- Delete forever ----------------------------------------------------------------------

    @Test
    fun `delete forever removes only the chosen tasks that are in Trash`() = runBlocking {
        val trashed = repo.addTask(draft(title = "trashed"))
        val done = repo.addTask(draft(title = "done"))
        val active = repo.addTask(draft(title = "active"))
        repo.completeTask(done.id)
        repo.trashTasks(listOf(trashed.id, done.id))

        // The active task's id is passed too, but it isn't in Trash: it must stay.
        val counts = repo.deleteTasksForever(listOf(trashed.id, done.id, active.id))

        assertEquals(PurgeCounts(tasks = 2, completedTasks = 1, lists = 0), counts)
        assertNull(repo.getTask(trashed.id))
        assertNull(repo.getTask(done.id))
        assertNotNull(repo.getTask(active.id))
    }

    @Test
    fun `deleting a list's group forever removes the list and the tasks trashed with it`() = runBlocking {
        val work = list("Work")
        val a = repo.addTask(draft(title = "a", list = "Work"))
        val b = repo.addTask(draft(title = "b", list = "Work"))
        repo.completeTask(b.id)
        val batch = repo.trashList(work.id)

        assertEquals(PurgeCounts(tasks = 2, completedTasks = 1, lists = 1), repo.deleteBatchForever(batch))
        assertNull(repo.getTask(a.id))
        assertNull(repo.getTask(b.id))
        assertEquals(0L, longQuery("SELECT COUNT(*) FROM lists WHERE id = ${work.id}"))
    }

    @Test
    fun `the list stays while a task deleted separately still points to it`() = runBlocking {
        val work = list("Work")
        val earlier = repo.addTask(draft(title = "deleted earlier", list = "Work"))
        repo.addTask(draft(title = "with the list", list = "Work"))
        repo.trashTasks(listOf(earlier.id))
        val batch = repo.trashList(work.id)

        assertEquals(PurgeCounts(tasks = 1, completedTasks = 0, lists = 0), repo.deleteBatchForever(batch))
        assertNotNull(repo.getTask(earlier.id))
        assertEquals(1L, longQuery("SELECT COUNT(*) FROM lists WHERE id = ${work.id}"))
        // Restoring the earlier task still brings the list back.
        repo.restoreTasks(listOf(earlier.id))
        assertTrue(repo.getLists().any { it.id == work.id })
    }

    @Test
    fun `delete forever never touches other batches`() = runBlocking {
        val one = repo.addTask(draft(title = "one"))
        val two = repo.addTask(draft(title = "two"))
        val first = repo.trashTasks(listOf(one.id))
        repo.trashTasks(listOf(two.id))
        repo.deleteBatchForever(first)
        assertNull(repo.getTask(one.id))
        assertNotNull(repo.getTask(two.id))
    }

    // ---- Automatic emptying ------------------------------------------------------------------

    @Test
    fun `automatic emptying removes items older than 30 days`() = runBlocking {
        val cleaner = TrashCleaner(repo, settings)
        val old = repo.addTask(draft(title = "old"))
        val active = repo.addTask(draft(title = "active", date = "2020-01-01"))
        repo.trashTasks(listOf(old.id))
        time.advanceDays(31)

        assertEquals(PurgeCounts(tasks = 1, completedTasks = 0, lists = 0), cleaner.run())
        assertNull(repo.getTask(old.id))
        assertNotNull(repo.getTask(active.id))
    }

    @Test
    fun `set to Never, the automatic emptying removes nothing`() = runBlocking {
        settings.setTrashAutoEmpty(false)
        val cleaner = TrashCleaner(repo, settings)
        val old = repo.addTask(draft(title = "old"))
        repo.trashTasks(listOf(old.id))
        time.advanceDays(400)

        assertNull(cleaner.run())
        assertNotNull(repo.getTask(old.id))
    }

    // ---- Completed pages ---------------------------------------------------------------------

    @Test
    fun `completed pages are newest first, by list and by search`() = runBlocking {
        val bill = repo.addTask(draft(title = "Pay internet bill", list = "Personal"))
        time.advanceMinutes(5)
        val upload = repo.addTask(draft(title = "Upload digital asset", list = "Work"))
        repo.addTask(draft(title = "Still active"))
        val trashed = repo.addTask(draft(title = "Pay rent"))
        repo.completeTask(bill.id)
        time.advanceMinutes(5)
        repo.completeTask(upload.id)
        repo.completeTask(trashed.id)
        repo.trashTasks(listOf(trashed.id))

        assertEquals(listOf("Upload digital asset", "Pay internet bill"), titles(repo.pageCompleted(null, "")))
        assertEquals(listOf("Upload digital asset"), titles(repo.pageCompleted(list("Work").id, "")))
        assertEquals(listOf("Pay internet bill"), titles(repo.pageCompleted(null, "pay")))
        assertEquals(emptyList<String>(), titles(repo.pageCompleted(list("Work").id, "pay")))
    }

    private suspend fun titles(source: PagingSource<Int, TaskEntity>): List<String> {
        val result = source.load(PagingSource.LoadParams.Refresh(key = null, loadSize = 50, placeholdersEnabled = false))
        return (result as PagingSource.LoadResult.Page).data.map { it.title }
    }
}
