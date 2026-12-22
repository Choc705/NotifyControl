package com.example.notifycontrol

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "seenSources",
    indices = [Index(value = ["seenKey"], unique = true)]
)
data class SeenSource ( //No channel ID for now, testing has shown getting a channel id is unreliable
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val conversationId: String?, //null for apps with no shortcutId
    val conversationLabel: String?, //Human-readable name instead of id
    val senderName: String?,
    val lastSeen: Long, //For sorting by recency
    val seenKey: String = buildSeenKey(packageName, conversationId, senderName) //derived, with unique index
) {
    init {
        require(packageName.isNotBlank())
        require(seenKey == buildSeenKey(packageName, conversationId, senderName)) {"seenKey doesn't match the fields"}
    }
}

fun buildSeenKey(packageName: String, conversationId: String?, senderName: String?): String =
    "$packageName|${conversationId ?: ""}|${senderName ?: ""}"