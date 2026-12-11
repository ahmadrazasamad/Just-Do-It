package com.justdoit.app.data.db

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.justdoit.app.data.TaskDraft
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TimeSource
import com.justdoit.app.data.db.entity.ListEntity
import org.junit.After
import org.junit.Before
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

/** A clock the tests move by hand. Starts at Fri 11 Dec 2026, 10:00 UTC. */
class FakeTime(start: LocalDateTime = LocalDateTime.of(2026, 12, 11, 10, 0)) : TimeSource {
    var now: Long = start.toInstant(ZoneOffset.UTC).toEpochMilli()
    override fun nowMillis(): Long = now
    override fun zone(): ZoneId = ZoneOffset.UTC
    fun advanceMinutes(minutes: Long) { now += TimeUnit.MINUTES.toMillis(minutes) }
    fun advanceDays(days: Long) { now += TimeUnit.DAYS.toMillis(days) }
}

/** A fresh in-memory database (seeded like on first install) and a repository for each test. */
abstract class DbTestBase {
    protected lateinit var db: JustDoItDatabase
    protected lateinit var time: FakeTime
    protected lateinit var repo: TaskRepository

    @Before
    fun openDb() {
        db = JustDoItDatabase.build(ApplicationProvider.getApplicationContext(), name = null)
        time = FakeTime()
        repo = TaskRepository(db, time)
    }

    @After
    fun closeDb() = db.close()

    protected val sql: SupportSQLiteDatabase get() = db.openHelper.writableDatabase

    protected suspend fun list(name: String): ListEntity = repo.getLists().first { it.name == name }

    protected suspend fun draft(
        title: String = "Task",
        list: String = "Personal",
        date: String = "2026-12-20",
        time: String = "09:00",
    ) = TaskDraft(listId = list(list).id, title = title, dueDate = LocalDate.parse(date), dueTime = LocalTime.parse(time))

    protected fun longQuery(query: String): Long = sql.query(query).use { it.moveToFirst(); it.getLong(0) }
}
