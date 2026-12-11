package com.justdoit.app.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Small read-only queries: the change counter and totals. */
@Dao
interface StatsDao {

    /** Increased by the database on every change to lists or tasks. */
    @Query("SELECT value FROM change_counter WHERE id = 1")
    suspend fun changeCounter(): Long

    @Query("SELECT value FROM change_counter WHERE id = 1")
    fun observeChangeCounter(): Flow<Long>

    @Query("SELECT COUNT(*) FROM tasks")
    fun observeTaskCount(): Flow<Int>
}
