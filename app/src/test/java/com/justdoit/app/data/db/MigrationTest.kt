package com.justdoit.app.data.db

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Builds a database exactly as an older app version left it, from the exported schema file
 * (app/schemas/…/<version>.json, committed with every version).
 */
object SchemaFiles {
    val dir = File("schemas/${JustDoItDatabase::class.java.name}")

    fun versions(): List<Int> = dir.listFiles()!!.map { it.nameWithoutExtension.toInt() }.sorted()

    fun identityHash(version: Int): String =
        JSONObject(File(dir, "$version.json").readText()).getJSONObject("database").getString("identityHash")

    /** Creates database file [name] with the tables, indexes and triggers of schema [version]. */
    fun create(context: Context, name: String, version: Int): SQLiteDatabase {
        val schema = JSONObject(File(dir, "$version.json").readText()).getJSONObject("database")
        val file = context.getDatabasePath(name).also { it.parentFile?.mkdirs(); it.delete() }
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val entities = schema.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val entity = entities.getJSONObject(i)
            val table = entity.getString("tableName")
            fun run(sql: String) = db.execSQL(sql.replace("\${TABLE_NAME}", table))
            run(entity.getString("createSql"))
            entity.optJSONArray("indices")?.let { a -> for (j in 0 until a.length()) run(a.getJSONObject(j).getString("createSql")) }
            entity.optJSONArray("contentSyncTriggers")?.let { a -> for (j in 0 until a.length()) run(a.getString(j)) }
        }
        val setup = schema.getJSONArray("setupQueries")
        for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.version = version
        return db
    }
}

/**
 * Migration setup. Each older exported schema is rebuilt and opened with the current app, which
 * runs the migrations and then checks the result against the current schema (Room refuses to
 * open a database that doesn't match). With only version 1 there's nothing to migrate yet; the
 * other tests already guard the rules every future migration must keep.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val opened = mutableListOf<JustDoItDatabase>()

    private fun openWithApp(name: String): JustDoItDatabase = JustDoItDatabase.build(context, name).also { opened += it }

    @Before
    @After
    fun cleanUp() {
        opened.forEach { it.close() }
        opened.clear()
        context.databaseList().forEach { context.deleteDatabase(it) }
    }

    @Test
    fun `there is an exported schema for every version`() {
        assertEquals((1..JustDoItDatabase.VERSION).toList(), SchemaFiles.versions())
    }

    @Test
    fun `the current database matches the exported schema file`() = runBlocking {
        val db = openWithApp("current.db")
        db.listDao().getLists() // opens it
        val hash = db.openHelper.readableDatabase.query("SELECT identity_hash FROM room_master_table WHERE id = 42").use {
            it.moveToFirst(); it.getString(0)
        }
        assertEquals(SchemaFiles.identityHash(JustDoItDatabase.VERSION), hash)
    }

    @Test
    fun `every older version migrates to the current one, keeping the data`() = runBlocking {
        for (version in SchemaFiles.versions()) {
            val name = "from-$version.db"
            SchemaFiles.create(context, name, version).use { old ->
                old.execSQL("INSERT INTO lists (uid, name, sort_order, is_default, created_at, updated_at) VALUES ('u1', 'Mine', 0, 1, 0, 0)")
            }
            val db = openWithApp(name) // runs the migrations; Room validates the result
            assertEquals(listOf("Mine"), db.listDao().getLists().map { it.name })
        }
    }

    @Test
    fun `opening an existing database never re-creates starting lists`() = runBlocking {
        // A user who deleted every starting list except the one they renamed.
        SchemaFiles.create(context, DB, JustDoItDatabase.VERSION).use { old ->
            old.execSQL("INSERT INTO lists (uid, name, sort_order, is_default, created_at, updated_at) VALUES ('u1', 'Mine', 0, 1, 0, 0)")
        }
        val db = openWithApp(DB)
        assertEquals(listOf("Mine"), db.listDao().getLists().map { it.name })
        // The triggers and the change counter's row were added on open.
        assertEquals(0L, db.statsDao().changeCounter())
        db.openHelper.writableDatabase.query("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name LIKE 'jdi_%'").use {
            it.moveToFirst()
            assertEquals(DatabaseTriggers.ALL.size, it.getInt(0))
        }
    }

    @Test
    fun `a database from an unknown version is refused, never wiped`() = runBlocking {
        SchemaFiles.create(context, DB, JustDoItDatabase.VERSION).use { old ->
            old.execSQL("INSERT INTO lists (uid, name, sort_order, is_default, created_at, updated_at) VALUES ('u1', 'Mine', 0, 1, 0, 0)")
            old.version = 99 // e.g. made by a newer app version
        }
        try {
            openWithApp(DB).listDao().getLists()
            fail("Opened a database it has no migration for")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty(), e.message.orEmpty().contains("igration"))
        }
        opened.forEach { it.close() }
        opened.clear()
        SQLiteDatabase.openDatabase(context.getDatabasePath(DB).path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            raw.rawQuery("SELECT name FROM lists", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Mine", c.getString(0))
            }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
