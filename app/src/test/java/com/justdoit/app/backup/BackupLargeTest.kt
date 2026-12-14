package com.justdoit.app.backup

import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.db.DbTestBase
import com.justdoit.app.data.db.FakeTime
import com.justdoit.app.data.db.JustDoItDatabase
import com.justdoit.app.data.db.entity.TaskEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID

/**
 * The 20,000-task test for backups: exporting, importing (Replace and Merge) and CSV all finish,
 * keep every task, and stay reasonably quick. (Times are on the PC, so the limits are loose; they
 * catch something going badly wrong, such as a step that slows down with every task.)
 */
@RunWith(RobolectricTestRunner::class)
class BackupLargeTest : DbTestBase() {

    @Test
    fun `20,000 tasks export and import back, quickly`() = runBlocking {
        val lists = repo.getLists()
        val start = LocalDate.parse("2026-01-01")
        val batches = List(50) { UUID.randomUUID().toString() }
        val (_, fillMs) = timed { db.withTransaction {
            repeat(COUNT) { i ->
                db.taskDao().insert(
                    TaskEntity(
                        uid = UUID.randomUUID().toString(),
                        listId = lists[i % lists.size].id,
                        title = "Task number $i with a realistic length title",
                        note = if (i % 4 == 0) "A note, with \"quotes\" and a comma" else null,
                        dueDate = start.plusDays((i % 700).toLong()),
                        dueTime = LocalTime.of(i % 24, (i % 12) * 5),
                        completedAt = if (i % 3 == 0) time.now else null,
                        trashedAt = if (i % 20 == 19) time.now else null,
                        trashBatch = if (i % 20 == 19) batches[i / 100 % batches.size] else null,
                        createdAt = time.now,
                        updatedAt = time.now,
                        sortOrder = i.toLong(),
                    ),
                )
            }
        } }
        val store = BackupStore(db, repo, time)

        val (json, exportMs) = timed { ByteArrayOutputStream().also { store.writeJson(it) }.toByteArray() }
        val (_, csvMs) = timed { ByteArrayOutputStream().also { store.writeCsv(it) }.size() }
        val data = BackupFormat.read(ByteArrayInputStream(json))
        assertEquals(COUNT, data.tasks.size)

        val other = JustDoItDatabase.build(ApplicationProvider.getApplicationContext(), name = null)
        try {
            val otherStore = BackupStore(other, TaskRepository(other, FakeTime()), FakeTime())
            val (_, replaceMs) = timed { otherStore.replaceWith(data) }
            assertEquals(COUNT, other.taskDao().getAll().size)
            // Merging the same backup again changes nothing and adds nothing; into an empty
            // phone it adds everything.
            val empty = JustDoItDatabase.build(ApplicationProvider.getApplicationContext(), name = null)
            val (_, mergeNewMs) = try {
                timed { BackupStore(empty, TaskRepository(empty, FakeTime()), FakeTime()).merge(data) }.also {
                    assertEquals(COUNT, empty.taskDao().getAll().size)
                }
            } finally {
                empty.close()
            }
            val (_, mergeMs) = timed { otherStore.merge(data) }
            assertEquals(COUNT, other.taskDao().getAll().size)

            println("20,000 tasks: one-by-one fill $fillMs ms, JSON ${json.size / 1024} KB in $exportMs ms, CSV $csvMs ms, replace $replaceMs ms, merge (same) $mergeMs ms, merge (new) $mergeNewMs ms")
            listOf(exportMs, csvMs, replaceMs, mergeMs, mergeNewMs).forEach { assertTrue("A step took $it ms", it < LIMIT_MS) }
        } finally {
            other.close()
        }
    }

    private suspend fun <T> timed(block: suspend () -> T): Pair<T, Long> {
        val started = System.nanoTime()
        val result = block()
        return result to (System.nanoTime() - started) / 1_000_000
    }

    private companion object {
        const val COUNT = 20_000
        const val LIMIT_MS = 30_000L
    }
}
