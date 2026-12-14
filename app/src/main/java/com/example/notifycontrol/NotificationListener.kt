package com.example.notifycontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat

class NotificationListener : NotificationListenerService() {

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }
    private val mutedSenders = emptySet<String>() //Hard coded set of muted notif senders e.g. phone numbers --> change to setOf(...) later
    private val lastAllowed = mutableMapOf<String, Long>() //Map for key, time for last time a notif went through
    private val suppressedCount = mutableMapOf<String, Int>() //Map for counting amount of blocked notif per sender
    private val throttleWindowMs = 10_000L //Hard coded test val for amount of time before a new notif is allowed to send

    //Hardcoded test values
    private val rules = listOf(
        Rule(action = Action.THROTTLE, packageName = "com.google.android.apps.messaging",
            intervalMs = 10_000L, overflowMode = OverflowMode.SUMMARIZE), //RULE for entire MSG app
        Rule(action = Action.MUTE, packageName = "com.google.android.apps.messaging",
            senderName = "(650) 555-1213")
    )

    //When listener to notifications connects
    override fun onListenerConnected() {
        Log.d("NotifListener", "Listener connected")

        //Create notification channel
        val channel = NotificationChannel(
            "test_channel",
            "Test Channel",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        notificationManager.createNotificationChannel(channel)
    }

    //When a notification is posted
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) {return} //Prevents infinite recursion
        if (sbn.isOngoing) {return} //Ignores ongoing notifs e.g. music player, running timer, file download, "App doing work in background", etc.

        val title = sbn.notification.extras.getString(Notification.EXTRA_TITLE) //Notif title (e.g. person's phone number)
        if (title == null) {return}

        val text = sbn.notification.extras.getString(Notification.EXTRA_TEXT) //Notif content

        val info = extractInfo(sbn)
        //test matching functions
        val winner = rules.filter{matches(it, info)}.maxByOrNull {specificity(it)}
        val a = winner?.action
        Log.d("NotifListener", "$a")
        if (winner == null) return


        //Blocks notifs from muted senders
        if (mutedSenders.contains(title)) {
            cancelNotification(sbn.key)
            return
        }
        val conversationKey = sbn.packageName + "|" + title //Key for lastAllowed map
        val now = System.currentTimeMillis()
        val last = lastAllowed[conversationKey]?: 0L

        //Blocks notif if too soon since last one, resets timer if not
        if (now - last < throttleWindowMs) {
            Log.d("NotifListener", "Notif suppressed")
            suppressedCount[conversationKey] = (suppressedCount[conversationKey] ?: 0) + 1
            cancelNotification(sbn.key)
            val count = suppressedCount[conversationKey] //literally just for printing in summary notif

            //Create a summary notif for throttled notifs
            val replacement = NotificationCompat.Builder(this, "test_channel")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Summary")
            .setContentText("$count more from $title")
            .setContentIntent(sbn.notification.contentIntent)
            .setSilent(true)
            .build()

            notificationManager.notify(conversationKey.hashCode(), replacement)
            Log.d("NotifyListener", "Summary for key=$conversationKey count=$count")
            return
        }
        else {
            lastAllowed[conversationKey] = now
            suppressedCount[conversationKey] = 0
            notificationManager.cancel(conversationKey.hashCode())
        }

        Log.d("NotifListener", "Notification from: " + sbn.packageName)
        Log.d("NotifListener", "Title: " + title + "\nText: " + text)
        val n = sbn.notification
        Log.d("NotifListener", "channel=${n.channelId} category=${n.category} shortcut=${n.shortcutId} group=${n.group} isSummary=${(n.flags and Notification.FLAG_GROUP_SUMMARY) != 0}")
        Log.d("NotifListener", "conversation_title=${n.extras.getString(Notification.EXTRA_CONVERSATION_TITLE)} is_group_conversation=${n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)}")
    }
}