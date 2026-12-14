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
    val mutedUntil: Long? = null,
    val intervalMs: Long? = null,
    val overflowMode: OverflowMode? = null,
    val enabled: Boolean = true
    //scopeKey
)

//Gets the level of specificity from non-null specificity values
fun specificity(rule: Rule): Int {
    var total = 0
    if (rule.senderName != null) {total += 8}
    if (rule.conversationId != null) {total += 4}
    if (rule.channelId != null) {total += 2}
    return total
}

