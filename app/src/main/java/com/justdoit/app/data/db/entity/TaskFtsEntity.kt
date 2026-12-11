package com.justdoit.app.data.db.entity

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

/**
 * Full-text search index over task titles and notes (all tasks: active, completed and in Trash).
 * It reads from the tasks table and Room keeps it in step with triggers. The unicode61 tokenizer
 * splits words correctly for Urdu and matches accented letters.
 */
@Fts4(contentEntity = TaskEntity::class, tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "tasks_fts")
data class TaskFtsEntity(
    val title: String,
    val note: String?,
)
