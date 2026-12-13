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
    private val mutedSenders = emptySet<String>()
    private val lastAllowed = mutableMapOf<String, Long>()
    private val throttleWindowMs = 10_000L

    override fun onListenerConnected() {
        Log.d("NotifListener", "Listener connected")
        val channel = NotificationChannel(
            "test_channel",
            "Test Channel",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        notificationManager.createNotificationChannel(channel)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) {return}

        val title = sbn.notification.extras.getString(Notification.EXTRA_TITLE)
        if (mutedSenders.contains(title)) {
            cancelNotification(sbn.key)
            return
        }
        val conversationKey = sbn.packageName + "|" + title
        val now = System.currentTimeMillis()
        val last = lastAllowed[conversationKey]?: 0L

        if (now - last < throttleWindowMs) {
            Log.d("NotifListener", "Notif suppressed")
            cancelNotification(sbn.key)
            return
        }
        else {lastAllowed[conversationKey] = now}

        val text = sbn.notification.extras.getString(Notification.EXTRA_TEXT)
        Log.d("NotifListener", "Notification from: " + sbn.packageName)
        Log.d("NotifListener", "Title: " + title + "\nText: " + text)


//        val replacement = NotificationCompat.Builder(this, "test_channel")
//            .setSmallIcon(android.R.drawable.ic_dialog_info)
//            .setContentTitle("Received Notif: " + title)
//            .setContentText("Text: " + text)
//            .setContentIntent(sbn.notification.contentIntent)
//            .build()
//
//        notificationManager.notify(1, replacement)
//        cancelNotification(sbn.key)
    }
}