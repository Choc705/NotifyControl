package com.example.notifycontrol

enum class Action {MUTE, THROTTLE, ALLOW}
enum class OverflowMode {DROP, SUMMARIZE} //Perhaps QUEUE later

data class Rule(
    val id: Long = 0,
    val action: Action,
    val packageName: String,
    val channelId: String? = null,
    val conversationId: String? = null,
    val senderName: String? = null,
    val mutedUntil: Long? = null, // null = forever for MUTE actions, enforced by other actions but ignored by the logic
    val intervalMs: Long? = null,
    val overflowMode: OverflowMode? = null,
    val enabled: Boolean = true
    //scopeKey
) {
    init {
        when (action) {
            Action.THROTTLE -> require(intervalMs != null && overflowMode != null && mutedUntil == null) {"THROTTLE needs intervalMs and overflowMode, and can't have mutedUntil"}
            Action.MUTE -> require(intervalMs == null && overflowMode == null) {"MUTE can't have intervalMs or overflowMode"}
            Action.ALLOW -> require(mutedUntil == null && intervalMs == null && overflowMode == null) {"ALLOW can't have intervalMs, overflowMode, or mutedUntil"}
        }
    }
}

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