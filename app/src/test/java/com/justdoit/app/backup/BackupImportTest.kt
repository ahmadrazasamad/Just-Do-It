package com.justdoit.app.backup

import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.TaskDraft
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.db.DbTestBase
import com.justdoit.app.data.db.FakeTime
import com.justdoit.app.data.db.JustDoItDatabase
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.RepeatType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime

/**
 * Backups: a JSON export imports back unchanged; Replace and Merge follow their rules; a broken
 * file or a failure half-way changes nothing.
 */
@RunWith(RobolectricTestRunner::class)
class BackupImportTest : DbTestBase() {

    private lateinit var store: BackupStore

    /** A second phone (a fresh install), to import into. */
    private lateinit var otherDb: JustDoItDatabase
    private lateinit var otherRepo: TaskRepository
    private lateinit var otherStore: BackupStore

    @Before
    fun setUpStores() {
        store = BackupStore(db, repo, time)
        otherDb = JustDoItDatabase.build(ApplicationProvider.getApplicationContext(), name = null)
        otherRepo = TaskRepository(otherDb, FakeTime())
        otherStore = BackupStore(otherDb, otherRepo, FakeTime())
    }

    @After
    fun closeOther() = otherDb.close()

    // ---- Helpers -----------------------------------------------------------------------------

    /** A bit of everything: repeats, notes, Urdu and emoji, snoozed, completed, Trash and a deleted list. */
    private suspend fun fillWithEverything() {
        val urdu = repo.addTask(draft(title = "کتاب خریدنی ہے 📚", list = "Personal"))
        repo.updateTask(urdu.id, TaskDraft(urdu.listId, "کتاب خریدنی ہے 📚", "نوٹ, with \"quotes\"\nand a new line", urdu.dueDate, urdu.dueTime))
        val weekly = repo.addTask(
            TaskDraft(
                listId = list("Work").id, title = "Upload digital asset", dueDate = LocalDate.parse("2026-01-31"), dueTime = LocalTime.of(20, 0),
                repeatType = RepeatType.WEEKLY, repeatInterval = 1, repeatWeekdays = 0b0100000, repeatIfMissed = IfMissed.CATCH_UP,
            ),
        )
        repo.completeTask(weekly.id) // creates the next occurrence in the same series
        val monthly = repo.addTask(
            TaskDraft(list("Default").id, "Pay rent", null, LocalDate.parse("2026-01-31"), LocalTime.of(9, 0), RepeatType.MONTHLY, 2),
        )
        repo.snoozeTask(monthly.id, time.now + 600_000)
        val gone = repo.addTask(draft(title = "Deleted on its own"))
        repo.trashTasks(listOf(gone.id))
        val shopping = list("Shopping")
        repo.addTask(draft(title = "Milk", list = "Shopping"))
        val bread = repo.addTask(draft(title = "Bread", list = "Shopping"))
        repo.completeTask(bread.id)
        repo.trashList(shopping.id)
        repo.createList("Ideas")
        time.advanceMinutes(5)
    }

    private suspend fun export(from: BackupStore = store): ByteArray =
        ByteArrayOutputStream().also { from.writeJson(it) }.toByteArray()

    private fun read(bytes: ByteArray): BackupData = BackupFormat.read(ByteArrayInputStream(bytes))

    /** Everything in a database, without its row ids (lists and tasks by UUID). */
    private suspend fun contents(from: BackupStore): Pair<List<BackupList>, List<BackupTask>> {
        val data = read(export(from))
        return data.lists.sortedBy { it.uid } to data.tasks.sortedBy { it.uid }
    }

    // ---- Round trip --------------------------------------------------------------------------

    @Test
    fun `a JSON export imports back unchanged`() = runBlocking {
        fillWithEverything()
        val before = contents(store)

        otherStore.replaceWith(read(export()))

        assertEquals(before.first, contents(otherStore).first)
        assertEquals(before.second, contents(otherStore).second)
        // Spot checks: the things most likely to be lost.
        val tasks = contents(otherStore).second
        assertTrue(tasks.any { it.title == "کتاب خریدنی ہے 📚" && it.note == "نوٹ, with \"quotes\"\nand a new line" })
        assertTrue(tasks.any { it.repeatType == RepeatType.WEEKLY && it.repeatIfMissed == IfMissed.CATCH_UP && it.completedAt != null })
        assertEquals(2, tasks.mapNotNull { it.trashBatch }.toSet().size) // the deleted list's batch and the single task's
        assertTrue(contents(otherStore).first.any { it.name == "Shopping" && it.trashedAt != null })
    }

    @Test
    fun `replace leaves exactly the backup's data`() = runBlocking {
        otherRepo.addTask(TaskDraft(otherRepo.getLists().first().id, "Only on the other phone", null, LocalDate.parse("2026-12-20"), LocalTime.NOON))
        fillWithEverything()

        otherStore.replaceWith(read(export()))

        assertEquals(contents(store), contents(otherStore))
        assertNull(otherDb.taskDao().getAll().firstOrNull { it.title == "Only on the other phone" })
    }

    // ---- Nothing changes on failure ---------------------------------------------------------

    @Test
    fun `a broken or cut-off file is refused before anything changes`() = runBlocking {
        fillWithEverything()
        val bytes = export()
        val counter = otherStore.changeCounter()
        for (broken in listOf(bytes.copyOf(bytes.size / 2), "not json".toByteArray(), "{\"format\":\"something-else\",\"lists\":[]}".toByteArray())) {
            try {
                read(broken)
                fail("A broken file was accepted")
            } catch (_: BackupFileException) {
            }
        }
        assertEquals(counter, otherStore.changeCounter())
        assertEquals(6, otherRepo.getLists().size)
    }

    @Test
    fun `a newer version's file with a new value says newer version, not damaged`() = runBlocking {
        fillWithEverything()
        val json = export().toString(Charsets.UTF_8)
        // What a later version might write: version 2 and a repeat type this version doesn't know.
        val newer = json.replaceFirst(Regex("\"schemaVersion\":\\s*1"), "\"schemaVersion\":2")
            .replaceFirst(Regex("\"repeatType\":\\s*\"[A-Z_]+\""), "\"repeatType\":\"HOURLY\"")
        assertTrue(newer.contains("HOURLY") && newer.contains("\"schemaVersion\":2"))
        try {
            read(newer.toByteArray())
            fail("Accepted")
        } catch (e: BackupFileException) {
            assertTrue(e.message, e.message!!.contains("newer version"))
        }
    }

    @Test
    fun `a repeat interval above 999 is refused as damaged`() = runBlocking {
        fillWithEverything()
        val json = export().toString(Charsets.UTF_8)
        val edited = json.replaceFirst(Regex("\"repeatInterval\":\\s*\\d+"), "\"repeatInterval\":100000")
        assertTrue(edited.contains("100000"))
        try {
            read(edited.toByteArray())
            fail("Accepted")
        } catch (e: BackupFileException) {
            assertTrue(e.message, e.message!!.contains("damaged"))
        }
    }

    @Test
    fun `a backup from a newer app version is refused`() {
        val newer = """{"format":"justdoit-backup","schemaVersion":99,"lists":[],"tasks":[]}"""
        try {
            read(newer.toByteArray())
            fail("Accepted")
        } catch (e: BackupFileException) {
            assertTrue(e.message!!.contains("newer version"))
        }
    }

    @Test
    fun `a failure half-way through an import rolls everything back`() = runBlocking {
        fillWithEverything()
        val good = read(export())
        // The last task can't be saved (blank title): the import must fail as a whole.
        val bad = good.copy(tasks = good.tasks + good.tasks.last().copy(uid = java.util.UUID.randomUUID().toString(), title = "   "))
        otherRepo.addTask(TaskDraft(otherRepo.getLists().first().id, "Keep me", null, LocalDate.parse("2026-12-20"), LocalTime.NOON))
        val before = contents(otherStore)

        for (attempt in listOf<suspend () -> Unit>({ otherStore.replaceWith(bad) }, { otherStore.merge(bad) })) {
            try {
                attempt()
                fail("The import should have failed")
            } catch (_: Exception) {
            }
            assertEquals(before, contents(otherStore))
        }
    }

    // ---- Merge -------------------------------------------------------------------------------

    @Test
    fun `merge after a reinstall combines the starting lists by name`() = runBlocking {
        fillWithEverything()
        val backup = read(export())

        val result = otherStore.merge(backup)

        // The six starting lists exist on both "phones" with different UUIDs: combined, not doubled.
        // Default, Education, Personal, Wishlist and Work are matched by name (Shopping is in Trash);
        // only those that got tasks count as combined (UI-003): Default, Personal and Work.
        assertEquals(3, result.listsCombined)
        val names = otherRepo.getLists().map { it.name }
        assertEquals(listOf("Default", "Education", "Personal", "Shopping", "Wishlist", "Work", "Ideas"), names)
        assertEquals(backup.tasks.size, result.tasksAdded)
        // Tasks land in the phone's own list of that name.
        val upload = otherDb.taskDao().getAll().single { it.title == "Upload digital asset" && it.completedAt == null }
        assertEquals(otherRepo.getLists().single { it.name == "Work" }.id, upload.listId)
        assertEquals(2, result.listsAdded) // "Ideas", and the deleted "Shopping" (in Trash, with its tasks)
        // The phone's default list stays the default.
        assertEquals("Default", otherRepo.getDefaultList()!!.name)
    }

    @Test
    fun `merging the same file again reports no combined lists`() = runBlocking {
        fillWithEverything()
        val backup = read(export())
        otherStore.merge(backup)

        val again = otherStore.merge(backup)

        assertEquals(0, again.listsCombined)
        assertEquals(0, again.listsAdded)
        assertEquals(0, again.tasksAdded)
        assertEquals(0, again.tasksUpdated)
    }

    @Test
    fun `merge keeps the newer version of each task and removes nothing`() = runBlocking {
        val shared = repo.addTask(draft(title = "Shared task"))
        val older = repo.addTask(draft(title = "Changed later on the phone"))
        otherStore.replaceWith(read(export()))
        // The phone (store) edits "Shared task" later; the other side edits the other one later.
        time.advanceMinutes(10)
        repo.updateTask(shared.id, TaskDraft(shared.listId, "Shared task, edited on phone 1", null, shared.dueDate, shared.dueTime))
        val otherOlder = otherDb.taskDao().getByUid(older.uid)!!
        val otherTime = FakeTime().apply { now = time.now + 60_000 }
        TaskRepository(otherDb, otherTime).updateTask(otherOlder.id, TaskDraft(otherOlder.listId, "Edited on phone 2", null, otherOlder.dueDate, otherOlder.dueTime))
        val onlyHere = otherRepo.addTask(TaskDraft(otherRepo.getLists().first().id, "Only on phone 2", null, LocalDate.parse("2026-12-20"), LocalTime.NOON))

        val result = otherStore.merge(read(export()))

        val tasks = otherDb.taskDao().getAll()
        assertEquals("Shared task, edited on phone 1", tasks.single { it.uid == shared.uid }.title) // backup newer: wins
        assertEquals("Edited on phone 2", tasks.single { it.uid == older.uid }.title) // phone newer: kept
        assertNotNull(tasks.singleOrNull { it.uid == onlyHere.uid }) // never removed
        assertEquals(1, result.tasksUpdated)
    }

    @Test
    fun `merge on the same phone changes nothing`() = runBlocking {
        fillWithEverything()
        val before = contents(store)
        val result = store.merge(read(export()))
        assertEquals(before, contents(store))
        assertEquals(0, result.tasksAdded + result.tasksUpdated + result.listsAdded + result.listsUpdated)
    }

    @Test
    fun `a task brought back by merge brings its list out of Trash`() = runBlocking {
        val work = list("Work")
        val task = repo.addTask(draft(title = "Still to do", list = "Work"))
        otherStore.replaceWith(read(export()))
        // Phone 1 deletes the list (and the task with it), then the user restores the task on phone 2 later.
        repo.trashList(work.id)
        val phone1 = read(export())
        val restoredLater = phone1.copy(tasks = phone1.tasks.map { if (it.uid == task.uid) it.copy(trashedAt = null, trashBatch = null, updatedAt = time.now + 1) else it })

        store.merge(restoredLater)

        assertFalse(repo.getTask(task.id)!!.isTrashed)
        assertTrue(repo.getLists().any { it.id == work.id }) // the list is in use again
    }
}
