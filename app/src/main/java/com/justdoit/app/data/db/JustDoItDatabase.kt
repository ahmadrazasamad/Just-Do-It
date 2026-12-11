package com.justdoit.app.data.db

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.justdoit.app.data.db.dao.ListDao
import com.justdoit.app.data.db.dao.StatsDao
import com.justdoit.app.data.db.dao.TaskDao
import com.justdoit.app.data.db.entity.ChangeCounterEntity
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.TaskEntity
import com.justdoit.app.data.db.entity.TaskFtsEntity
import java.util.UUID

/**
 * The app's database, designed once for all of version 1.
 *
 * Rules for every future version:
 * - Increase [version], add a [Migration] to [Migrations.ALL] and a migration test.
 * - Never use destructive migration: a missing migration must crash, not wipe the data.
 * - Never add code that creates the starting lists anywhere except [seedStartingLists].
 */
@Database(
    entities = [ListEntity::class, TaskEntity::class, TaskFtsEntity::class, ChangeCounterEntity::class],
    version = JustDoItDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class JustDoItDatabase : RoomDatabase() {

    abstract fun listDao(): ListDao
    abstract fun taskDao(): TaskDao
    abstract fun statsDao(): StatsDao

    companion object {
        const val VERSION = 1
        const val FILE_NAME = "justdoit.db"

        /** The starting lists, in order. The first one is the default list. */
        val STARTING_LISTS = listOf("Default", "Education", "Personal", "Shopping", "Wishlist", "Work")

        /** Builds the database (on the phone: [FILE_NAME]; in tests: in memory or a temp file). */
        fun build(context: Context, name: String? = FILE_NAME): JustDoItDatabase {
            val builder = if (name == null) {
                Room.inMemoryDatabaseBuilder(context, JustDoItDatabase::class.java)
            } else {
                Room.databaseBuilder(context, JustDoItDatabase::class.java, name)
            }
            return builder
                .addMigrations(*Migrations.ALL)
                .addCallback(Callbacks)
                .build()
        }

        /**
         * Inserts the six starting lists. Called only from [Callbacks.onCreate], i.e. once, when
         * the database file is first created. Opening, migrating or importing never calls it.
         */
        internal fun seedStartingLists(db: SupportSQLiteDatabase, now: Long) {
            STARTING_LISTS.forEachIndexed { index, name ->
                val values = ContentValues().apply {
                    put("uid", UUID.randomUUID().toString())
                    put("name", name)
                    put("sort_order", index)
                    put("is_default", if (index == 0) 1 else 0)
                    put("created_at", now)
                    put("updated_at", now)
                }
                db.insert("lists", SQLiteDatabase.CONFLICT_ABORT, values)
            }
        }
    }

    internal object Callbacks : RoomDatabase.Callback() {
        /** Runs once, when the database file is first created (never after a migration). */
        override fun onCreate(db: SupportSQLiteDatabase) {
            db.execSQL("INSERT OR IGNORE INTO change_counter (id, value) VALUES (1, 0)")
            seedStartingLists(db, System.currentTimeMillis())
        }

        /** Runs every time the database opens. */
        override fun onOpen(db: SupportSQLiteDatabase) {
            DatabaseTriggers.install(db)
        }
    }
}

/** Every migration, in order. Empty while the app is on its first database version. */
object Migrations {
    val ALL: Array<Migration> = emptyArray()
}
