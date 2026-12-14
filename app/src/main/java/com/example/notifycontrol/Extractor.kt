package com.example.notifycontrol

import android.app.Notification
import android.service.notification.StatusBarNotification

//Fills in NotifInfo
fun extractInfo(sbn: StatusBarNotification): NotifInfo {
    val n = sbn.notification
    val extras = n.extras

    val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
    val conversationId = n.shortcutId ?: extras.getString(Notification.EXTRA_CONVERSATION_TITLE)
    val senderName = if (!isGroup) extras.getString(Notification.EXTRA_TITLE) else null

    return NotifInfo(sbn.packageName, n.channelId, conversationId, senderName)
}