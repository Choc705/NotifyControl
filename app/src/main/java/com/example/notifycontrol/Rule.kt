package com.example.notifycontrol

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

enum class Action {MUTE, THROTTLE, ALLOW}
enum class OverflowMode {DROP, SUMMARIZE} //Perhaps QUEUE later

//Each instance is a row and each property is a column of the database
@Entity(
    tableName = "rules",
    indices = [Index(value = ["scopeKey"], unique = true)]
)
data class Rule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val action: Action,
    val packageName: String,
    val channelId: String? = null,
    val conversationId: String? = null,
    val senderName: String? = null,
    @ColumnInfo(name = "mutedUntil") val expiresAt: Long? = null, // null = forever for MUTE actions, enforced as null by other actions but ignored by the logic
    @ColumnInfo(name = "muteDurationMs") val durationMs: Long? = null, // null for forever and non-MUTE rules
    val intervalMs: Long? = null,
    val overflowMode: OverflowMode? = null,
    val enabled: Boolean = true,
    val scopeKey: String = buildScopeKey(packageName, channelId, conversationId, senderName)
) {
    init { //Throws error if fails these checks. A bad row means the list of rules won't update, old list stays.
        require(packageName.isNotBlank())
        require(scopeKey == buildScopeKey(packageName, channelId, conversationId, senderName)) {"scopeKey doesn't match the scope fields"}
        when (action) {
            Action.THROTTLE -> require(intervalMs != null && overflowMode != null && expiresAt == null && durationMs == null) {"THROTTLE needs intervalMs and overflowMode, and can't have expiresAt or durationMs"}
            Action.MUTE -> {require(intervalMs == null && overflowMode == null) {"MUTE can't have intervalMs or overflowMode"}
                require((expiresAt == null) == (durationMs == null)) {"expiresAt and durationMs can only either both be null or both be non-null"}}
            Action.ALLOW -> require(intervalMs == null && overflowMode == null) {"ALLOW can't have intervalMs or overflowMode"}
        }
    }
}

fun buildScopeKey(packageName: String, channelId: String?, conversationId: String?, senderName: String?): String =
    "$packageName|${channelId ?: ""}|${conversationId ?: ""}|${senderName ?: ""}"

//Small class to keep notif info
data class NotifInfo(
    val packageName: String,
    val channelId: String?,
    val conversationId: String?,
    val senderName: String?
)

//Gets the level of specificity from non-null specificity values
fun specificity(rule: Rule): Int {
    var total = 0
    if (rule.senderName != null) {total += 8}
    if (rule.conversationId != null) {total += 4}
    if (rule.channelId != null) {total += 2}
    return total
}

//Checks if notification matches a rule
fun matches(rule: Rule, info: NotifInfo): Boolean {
    return (rule.packageName == info.packageName
            && (rule.senderName == null || rule.senderName == info.senderName)
            && (rule.conversationId == null || rule.conversationId == info.conversationId)
            && (rule.channelId == null || rule.channelId == info.channelId))
}

//Checks if rule with a timer is expired
fun isExpired(rule: Rule, now: Long): Boolean = (rule.expiresAt != null && now >= rule.expiresAt)

//Find rule match
fun findWinner(rules: List<Rule>, info: NotifInfo, now: Long): Rule? =
    rules
        .filter { it.enabled }
        .filter { it.expiresAt == null || now < it.expiresAt }
        .filter { matches(it, info) }
        .maxByOrNull { specificity(it) }