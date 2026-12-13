package com.justdoit.app.backup

import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter

/**
 * Backup file names and which backups to keep.
 *
 * Regular backups (the daily one and "Back up now") are named
 * `JustDoIt-backup-2026-12-13-0930.json` (local date and time; `-2`, `-3`… if two land in the
 * same minute). Only files named like that are ever removed: safety backups made before a
 * Replace import (`JustDoIt-before-replace-…`), exports and any other file in the folder are
 * never touched.
 *
 * **Kept:** the newest backup of each of the last [DAILY_KEEP] days that have a backup, plus the
 * **first backup of every month, forever**. Everything else is removed.
 */
object BackupRetention {
    const val DAILY_KEEP = 14
    const val PREFIX = "JustDoIt-backup-"
    const val SAFETY_PREFIX = "JustDoIt-before-replace-"
    const val EXTENSION = ".json"

    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm")
    private val NAME = Regex("""^JustDoIt-backup-(\d{4}-\d{2}-\d{2}-\d{4})(?:-(\d+))?\.json$""")

    /** A regular backup file and when it was made (from its name). */
    data class Entry(val name: String, val at: LocalDateTime, val sameMinuteIndex: Int)

    /** The name for a regular backup made at [at]; [index] > 1 for a second one in the same minute. */
    fun fileName(at: LocalDateTime, index: Int = 1): String =
        PREFIX + at.format(STAMP) + (if (index > 1) "-$index" else "") + EXTENSION

    fun safetyFileName(at: LocalDateTime, index: Int = 1): String =
        SAFETY_PREFIX + at.format(STAMP) + (if (index > 1) "-$index" else "") + EXTENSION

    /** Reads a regular backup's name; null for any other file. */
    fun parse(name: String): Entry? {
        val match = NAME.matchEntire(name) ?: return null
        val at = try {
            LocalDateTime.parse(match.groupValues[1], STAMP)
        } catch (_: Exception) {
            return null
        }
        return Entry(name, at, match.groupValues[2].toIntOrNull() ?: 1)
    }

    /** Regular backups, oldest first. */
    fun backups(names: Collection<String>): List<Entry> =
        names.mapNotNull(::parse).sortedWith(compareBy({ it.at }, { it.sameMinuteIndex }))

    /** The newest regular backup among [names], or null. */
    fun latest(names: Collection<String>): String? = backups(names).lastOrNull()?.name

    /** Which of [names] to remove. Never a file that isn't a regular backup. */
    fun toDelete(names: Collection<String>): List<String> {
        val backups = backups(names)
        val keep = HashSet<String>()
        // The first backup of every month, forever.
        backups.groupBy { YearMonth.from(it.at) }.values.forEach { keep += it.first().name }
        // The newest backup of each of the last 14 days that have one.
        backups.groupBy { it.at.toLocalDate() }
            .toSortedMap(compareByDescending { it })
            .values
            .take(DAILY_KEEP)
            .forEach { keep += it.last().name }
        return backups.map { it.name }.filter { it !in keep }
    }
}
