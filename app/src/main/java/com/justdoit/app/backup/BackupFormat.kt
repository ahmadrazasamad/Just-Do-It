package com.justdoit.app.backup

import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import com.justdoit.app.data.TaskRepository
import com.justdoit.app.data.TextRules
import com.justdoit.app.data.TextCheck
import com.justdoit.app.data.NoteCheck
import com.justdoit.app.data.db.entity.IfMissed
import com.justdoit.app.data.db.entity.ListEntity
import com.justdoit.app.data.db.entity.RepeatType
import com.justdoit.app.data.db.entity.TaskEntity
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** A list as stored in a backup: everything but the phone's internal row id. */
data class BackupList(
    val uid: String,
    val name: String,
    val sortOrder: Int,
    val isDefault: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val trashedAt: Long?,
    val trashBatch: String?,
)

/** A task as stored in a backup: its list is named by the list's UUID, not a row id. */
data class BackupTask(
    val uid: String,
    val listUid: String,
    val title: String,
    val note: String?,
    val dueDate: LocalDate,
    val dueTime: LocalTime,
    val repeatType: RepeatType,
    val repeatInterval: Int,
    val repeatWeekdays: Int,
    val repeatAnchorDate: LocalDate?,
    val repeatIfMissed: IfMissed,
    val seriesUid: String?,
    val createdFromUid: String?,
    val snoozedUntil: Long?,
    val completedAt: Long?,
    val trashedAt: Long?,
    val trashBatch: String?,
    val createdAt: Long,
    val updatedAt: Long,
    val sortOrder: Long,
)

/** A whole backup, read from a file and checked. */
data class BackupData(
    val schemaVersion: Int,
    val exportedAt: Long,
    val lists: List<BackupList>,
    val tasks: List<BackupTask>,
) {
    val activeTasks: Int get() = tasks.count { it.trashedAt == null && it.completedAt == null }
    val completedTasks: Int get() = tasks.count { it.trashedAt == null && it.completedAt != null }
    val trashedTasks: Int get() = tasks.count { it.trashedAt != null }
}

/** The file can't be imported. Nothing has been changed when this is thrown. */
class BackupFileException(message: String) : Exception(message)

/**
 * The JSON backup format: lists and tasks (active, completed and in Trash) with every field,
 * so an import restores them exactly. Times are milliseconds since 1970 (UTC); due dates and
 * times are the calendar date and local time, as in the database.
 *
 * Version history of [SCHEMA_VERSION]:
 * - 1: the first format (database version 1).
 */
object BackupFormat {
    const val FORMAT = "justdoit-backup"
    const val SCHEMA_VERSION = 1
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")

    // ---- Writing ---------------------------------------------------------------------------

    /** Writes a backup of [lists] and [tasks] (all of them, including Trash). Closes nothing. */
    fun write(out: OutputStream, lists: List<ListEntity>, tasks: List<TaskEntity>, exportedAt: Long, changeCounter: Long) {
        val uidOfList = lists.associate { it.id to it.uid }
        val writer = JsonWriter(OutputStreamWriter(out, Charsets.UTF_8))
        writer.setIndent(" ")
        writer.beginObject()
        writer.name("format").value(FORMAT)
        writer.name("schemaVersion").value(SCHEMA_VERSION.toLong())
        writer.name("app").value("JUST DO IT")
        writer.name("exportedAt").value(exportedAt)
        writer.name("exportedAtText").value(DateTimeFormatter.ISO_INSTANT.format(Instant.ofEpochMilli(exportedAt)))
        writer.name("changeCounter").value(changeCounter)
        writer.name("lists").beginArray()
        for (list in lists) {
            writer.beginObject()
            writer.name("uid").value(list.uid)
            writer.name("name").value(list.name)
            writer.name("sortOrder").value(list.sortOrder.toLong())
            writer.name("isDefault").value(list.isDefault)
            writer.name("createdAt").value(list.createdAt)
            writer.name("updatedAt").value(list.updatedAt)
            writer.name("trashedAt").nullableLong(list.trashedAt)
            writer.name("trashBatch").nullableString(list.trashBatch)
            writer.endObject()
        }
        writer.endArray()
        writer.name("tasks").beginArray()
        for (task in tasks) {
            writer.beginObject()
            writer.name("uid").value(task.uid)
            writer.name("listUid").value(uidOfList.getValue(task.listId))
            writer.name("title").value(task.title)
            writer.name("note").nullableString(task.note)
            writer.name("dueDate").value(task.dueDate.toString())
            writer.name("dueTime").value(task.dueTime.format(TIME))
            writer.name("repeatType").value(task.repeatType.name)
            writer.name("repeatInterval").value(task.repeatInterval.toLong())
            writer.name("repeatWeekdays").value(task.repeatWeekdays.toLong())
            writer.name("repeatAnchorDate").nullableString(task.repeatAnchorDate?.toString())
            writer.name("repeatIfMissed").value(task.repeatIfMissed.name)
            writer.name("seriesUid").nullableString(task.seriesUid)
            writer.name("createdFromUid").nullableString(task.createdFromUid)
            writer.name("snoozedUntil").nullableLong(task.snoozedUntil)
            writer.name("completedAt").nullableLong(task.completedAt)
            writer.name("trashedAt").nullableLong(task.trashedAt)
            writer.name("trashBatch").nullableString(task.trashBatch)
            writer.name("createdAt").value(task.createdAt)
            writer.name("updatedAt").value(task.updatedAt)
            writer.name("sortOrder").value(task.sortOrder)
            writer.endObject()
        }
        writer.endArray()
        writer.endObject()
        writer.flush()
    }

    private fun JsonWriter.nullableLong(value: Long?): JsonWriter = if (value == null) nullValue() else value(value)
    private fun JsonWriter.nullableString(value: String?): JsonWriter = if (value == null) nullValue() else value(value)

    // ---- Reading ---------------------------------------------------------------------------

    /**
     * Reads and checks a whole backup. Throws [BackupFileException] (with a message for the user)
     * if the file isn't a JUST DO IT backup, comes from a newer version of the app, or is damaged
     * or incomplete. Nothing is imported unless the whole file reads and checks out.
     */
    fun read(input: InputStream): BackupData {
        val data = try {
            JsonReader(InputStreamReader(input, Charsets.UTF_8)).use { readTop(it) }
        } catch (e: BackupFileException) {
            throw e
        } catch (e: Exception) {
            // Malformed JSON, a cut-off file, wrong value types…
            throw BackupFileException("This file is damaged or incomplete, so nothing was imported.")
        }
        check(data)
        return data
    }

    private fun readTop(reader: JsonReader): BackupData {
        var format: String? = null
        var schemaVersion: Int? = null
        var exportedAt = 0L
        var lists: List<BackupList>? = null
        var tasks: List<BackupTask>? = null
        if (reader.peek() != JsonToken.BEGIN_OBJECT) throw notABackup()
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "format" -> format = reader.nextString()
                "schemaVersion" -> schemaVersion = reader.nextInt()
                "exportedAt" -> exportedAt = reader.nextLong()
                "lists" -> {
                    // The format and version lines come first in every backup the app writes:
                    // check them before reading any list or task, since a newer version's
                    // values (a new repeat type…) would otherwise look like damage.
                    checkHeader(format, schemaVersion)
                    lists = readArray(reader) { readList(it) }
                }
                "tasks" -> {
                    checkHeader(format, schemaVersion)
                    tasks = readArray(reader) { readTask(it) }
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        if (reader.peek() != JsonToken.END_DOCUMENT) throw damaged()
        if (format != FORMAT) throw notABackup()
        val version = schemaVersion ?: throw damaged()
        if (version > SCHEMA_VERSION) throw newerVersion()
        if (version < 1) throw damaged()
        return BackupData(version, exportedAt, lists ?: throw damaged(), tasks ?: throw damaged())
    }

    private fun checkHeader(format: String?, schemaVersion: Int?) {
        if (format != FORMAT) throw notABackup()
        if (schemaVersion != null && schemaVersion > SCHEMA_VERSION) throw newerVersion()
    }

    private fun newerVersion() =
        BackupFileException("This backup was made by a newer version of JUST DO IT. Update the app, then import it.")

    private fun <T> readArray(reader: JsonReader, item: (JsonReader) -> T): List<T> {
        val result = ArrayList<T>()
        reader.beginArray()
        while (reader.hasNext()) result += item(reader)
        reader.endArray()
        return result
    }

    private fun readList(reader: JsonReader): BackupList {
        val f = readFields(reader)
        return BackupList(
            uid = f.string("uid"),
            name = f.string("name"),
            sortOrder = f.long("sortOrder").toInt(),
            isDefault = f.boolean("isDefault"),
            createdAt = f.long("createdAt"),
            updatedAt = f.long("updatedAt"),
            trashedAt = f.longOrNull("trashedAt"),
            trashBatch = f.stringOrNull("trashBatch"),
        )
    }

    private fun readTask(reader: JsonReader): BackupTask {
        val f = readFields(reader)
        return BackupTask(
            uid = f.string("uid"),
            listUid = f.string("listUid"),
            title = f.string("title"),
            note = f.stringOrNull("note"),
            dueDate = LocalDate.parse(f.string("dueDate")),
            dueTime = LocalTime.parse(f.string("dueTime"), TIME),
            repeatType = RepeatType.valueOf(f.string("repeatType")),
            repeatInterval = f.long("repeatInterval").toInt(),
            repeatWeekdays = f.long("repeatWeekdays").toInt(),
            repeatAnchorDate = f.stringOrNull("repeatAnchorDate")?.let(LocalDate::parse),
            repeatIfMissed = IfMissed.valueOf(f.string("repeatIfMissed")),
            seriesUid = f.stringOrNull("seriesUid"),
            createdFromUid = f.stringOrNull("createdFromUid"),
            snoozedUntil = f.longOrNull("snoozedUntil"),
            completedAt = f.longOrNull("completedAt"),
            trashedAt = f.longOrNull("trashedAt"),
            trashBatch = f.stringOrNull("trashBatch"),
            createdAt = f.long("createdAt"),
            updatedAt = f.long("updatedAt"),
            sortOrder = f.long("sortOrder"),
        )
    }

    /** One object's values by name: strings, numbers (as strings, read exactly), booleans, nulls. */
    private class Fields(private val values: Map<String, Any?>) {
        fun string(name: String): String = values[name] as? String ?: throw damaged()
        fun stringOrNull(name: String): String? = if (values[name] == null) null else string(name)
        fun long(name: String): Long = (values[name] as? Number)?.toLong() ?: throw damaged()
        fun longOrNull(name: String): Long? = if (values[name] == null) null else long(name)
        fun boolean(name: String): Boolean = values[name] as? Boolean ?: throw damaged()
    }

    private fun readFields(reader: JsonReader): Fields {
        val values = HashMap<String, Any?>()
        reader.beginObject()
        while (reader.hasNext()) {
            val name = reader.nextName()
            values[name] = when (reader.peek()) {
                JsonToken.STRING -> reader.nextString()
                JsonToken.NUMBER -> reader.nextString().let { it.toLongOrNull() ?: throw damaged() }
                JsonToken.BOOLEAN -> reader.nextBoolean()
                JsonToken.NULL -> reader.nextNull().let { null }
                else -> reader.skipValue().let { null }
            }
        }
        reader.endObject()
        return Fields(values)
    }

    // ---- Checks ----------------------------------------------------------------------------

    /** The same rules the app applies when saving, so an import can't bring in anything it refuses. */
    private fun check(data: BackupData) {
        val listUids = HashSet<String>()
        for (list in data.lists) {
            requireUid(list.uid)
            if (!listUids.add(list.uid)) throw damaged()
            val name = TextRules.checkListName(list.name)
            if (name !is TextCheck.Valid || name.text != list.name) throw damaged()
            if ((list.trashedAt == null) != (list.trashBatch == null)) throw damaged()
        }
        val defaults = data.lists.filter { it.isDefault }
        if (defaults.size != 1 || defaults.single().trashedAt != null) throw damaged()
        val activeNames = data.lists.filter { it.trashedAt == null }.map { TextRules.nameKey(it.name) }
        if (activeNames.size != activeNames.toSet().size) throw damaged()

        val taskUids = HashSet<String>()
        for (task in data.tasks) {
            requireUid(task.uid)
            if (!taskUids.add(task.uid)) throw damaged()
            if (task.listUid !in listUids) throw damaged()
            val title = TextRules.checkTitle(task.title)
            if (title !is TextCheck.Valid || title.text != task.title) throw damaged()
            val note = TextRules.checkNote(task.note)
            if (note !is NoteCheck.Valid || note.note != task.note) throw damaged()
            if (task.repeatInterval !in 1..TaskRepository.MAX_REPEAT_INTERVAL || task.repeatWeekdays !in 0..127) throw damaged()
            if (task.repeatType == RepeatType.WEEKLY && task.repeatWeekdays == 0) throw damaged()
            if ((task.trashedAt == null) != (task.trashBatch == null)) throw damaged()
        }
    }

    private fun requireUid(uid: String) {
        try {
            UUID.fromString(uid)
        } catch (_: IllegalArgumentException) {
            throw damaged()
        }
    }

    private fun notABackup() = BackupFileException("This isn't a JUST DO IT backup file, so nothing was imported.")
    private fun damaged() = BackupFileException("This file is damaged or incomplete, so nothing was imported.")
}
