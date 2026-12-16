package com.example.notifycontrol

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface RuleDao {

    //Insert object as a row
    //onConflict occurs when unique scopeKey already exists
    //suspend runs function on a separate thread
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(rule: Rule): Long

    //Delete row
    @Delete
    suspend fun delete(rule: Rule)

    //Flow is stream of values over time, Room emits new list of rules every time the table changes
    //Flow handles its own background work so suspend not required
    @Query("SELECT * FROM rules")
    fun observeAll(): Flow<List<Rule>>

    //Counts the number of rules in the database
    @Query("SELECT COUNT(*) FROM rules")
    suspend fun count(): Int

    //Edits the rule
    @Update
    suspend fun update(rule: Rule)
}