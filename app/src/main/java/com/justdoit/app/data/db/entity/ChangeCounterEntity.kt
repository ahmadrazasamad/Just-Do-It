package com.justdoit.app.data.db.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A single row whose [value] the database itself increases on every change to lists or tasks
 * (see DatabaseTriggers). The daily backup compares it with the value it last saved, and skips
 * the backup when nothing changed.
 */
@Entity(tableName = "change_counter")
data class ChangeCounterEntity(
    @PrimaryKey
    val id: Int = ROW_ID,
    val value: Long = 0,
) {
    companion object {
        const val ROW_ID = 1
    }
}
