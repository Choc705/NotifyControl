package com.example.notifycontrol

import android.app.Notification
import android.service.notification.StatusBarNotification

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

//Small class to keep notif info
data class NotifInfo(
    val packageName: String,
    val channelId: String?,
    val conversationId: String?,
    val senderName: String?
)

//Fills in NotifInfo
fun extractInfo(sbn: StatusBarNotification): NotifInfo {
    val n = sbn.notification
    val extras = n.extras

    val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
    val conversationId = n.shortcutId ?: extras.getString(Notification.EXTRA_CONVERSATION_TITLE)
    val senderName = if (!isGroup) extras.getString(Notification.EXTRA_TITLE) else null

    return NotifInfo(sbn.packageName, n.channelId, conversationId, senderName)
}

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