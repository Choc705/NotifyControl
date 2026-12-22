package com.example.notifycontrol

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SeenSourceDao {
    //Similar Structure to RuleDao
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfNew(seenSource: SeenSource): Long //Returns -1 if row already exists

    //Is delete necessary?
    @Delete
    suspend fun delete(seenSource: SeenSource)

    @Query("SELECT * FROM seenSources")
    fun observeAll(): Flow<List<SeenSource>>

    @Query("""UPDATE seenSources
        SET lastSeen = :now, conversationLabel = COALESCE(:label, conversationLabel)
        WHERE seenKey = :key""")
    suspend fun touch(key: String, now: Long, label: String?)

    data class ConversationOption(val conversationId: String, val conversationLabel: String?)

    @Query("""SELECT conversationId, MAX(conversationLabel) AS conversationLabel
    FROM seenSources
    WHERE packageName = :pkg AND conversationId IS NOT NULL
    GROUP BY conversationId
    ORDER BY MAX(lastSeen) DESC""")
    fun  observeConversations(pkg: String): Flow<List<ConversationOption>>

    @Query("""SELECT senderName FROM seenSources
    WHERE packageName = :pkg AND senderName IS NOT NULL
    AND (:conversationId IS NULL OR conversationId = :conversationId)
    GROUP BY senderName
    ORDER BY MAX(lastSeen) DESC""")
    fun observeSenders(pkg: String, conversationId: String?): Flow<List<String>>

    @Query("DELETE FROM seenSources WHERE lastSeen < :cutoff AND conversationId NOT IN (SELECT conversationId FROM rules WHERE conversationId IS NOT NULL)")
    suspend fun pruneOlderThan(cutoff: Long)

    @Query("""SELECT conversationId, MAX(conversationLabel) AS conversationLabel
        FROM seenSources
        WHERE conversationId IS NOT NULL
        GROUP BY conversationId""")
    fun observeAllConversationLabels(): Flow<List<ConversationOption>>
}

