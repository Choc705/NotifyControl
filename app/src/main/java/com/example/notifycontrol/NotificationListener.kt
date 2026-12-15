package com.example.notifycontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat

class NotificationListener : NotificationListenerService() {

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }
    private val mutedSenders = emptySet<String>() //Hard coded set of muted notif senders e.g. phone numbers --> change to setOf(...) later
    private val lastAllowed = mutableMapOf<Long, Long>() //Map for key, time for last time a notif went through
    private val suppressedCount = mutableMapOf<Long, Int>() //Map for counting amount of blocked notif per sender

    //Hardcoded test values
    private val rules = listOf(
        Rule(action = Action.THROTTLE, packageName = "com.google.android.apps.messaging",
            intervalMs = 10_000L, overflowMode = OverflowMode.SUMMARIZE), //RULE for entire MSG app
        Rule(action = Action.MUTE, id = 1, packageName = "com.google.android.apps.messaging",
            senderName = "(650) 555-1211"), //RULE for specific sender
        Rule(action = Action.ALLOW, id = 2, packageName = "com.google.android.apps.messaging",
            senderName = "(650) 555-1213"),
        Rule(action = Action.THROTTLE, id = 3, packageName = "com.google.android.apps.messaging",
            intervalMs = 10_000L, overflowMode = OverflowMode.SUMMARIZE, senderName = "(650) 555-1215")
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
        if (title == null) {return} //NOTE: App-level rules without a title might need to be let through, maybe edit later

        val text = sbn.notification.extras.getString(Notification.EXTRA_TEXT) //Notif content

        val info = extractInfo(sbn)
        val now = System.currentTimeMillis()

        //Find best matching rule, return if found none
        val winner = rules
            .filter {it.enabled}
            .filter {it.mutedUntil == null || now < it.mutedUntil}
            .filter{matches(it, info)}
            .maxByOrNull {specificity(it)}
        Log.d("NotifListener", "Notif Action: ${winner?.action?: "NOT FOUND"}")
        if (winner == null) return

        //Take the appropriate action based on rule
        when (winner.action) {
            //Allow rule returns without cancelling (posts notif normally)
            Action.ALLOW -> return
            Action.MUTE -> {
                //Cancels notif if time is up or if mutedUntil is null (set to forever) (filtered for this during match)
                cancelNotification(sbn.key)
            }
            Action.THROTTLE -> {

                val last = lastAllowed[winner.id]?: 0L //Using winner.id for now, maybe change later

                //If time isn't up yet, cancel completely for DROP overflow mode, summarize for SUMMARIZE mode
                if (now - last < (winner.intervalMs ?: return)) {
                    Log.d("NotifListener", "Throttle Notif Suppressed")
                    cancelNotification(sbn.key)

                    if (winner.overflowMode == OverflowMode.DROP) {return}
                    else if (winner.overflowMode == OverflowMode.SUMMARIZE) {
                        suppressedCount[winner.id] = (suppressedCount[winner.id] ?: 0) + 1

                        //Get name of the app if rule is app-level specificity, else just get title
                        //In a try block because name lookup could fail and throw NameNotFoundException. Maybe find better solution with <queries> in manifest later.
                        val summaryName = try {
                            if (specificity(winner) == 0) {
                                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
                            } else {title}
                        } catch (_: Exception) {title}

                        //Build replacement notif for summary
                        val replacement = NotificationCompat.Builder(this, "test_channel") //EDIT CHANNELS LATER
                            .setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle("Summary")
                            .setContentText("${suppressedCount[winner.id]} more from $summaryName")
                            .setContentIntent(sbn.notification.contentIntent) //NOTE: tapping summary notif opens whichever chat triggered last suppression, app-level specificity will be weird, perhaps edit later
                            .setSilent(true)
                            .build()

                        notificationManager.notify(winner.id.toInt(), replacement)
                        Log.d("NotifListener", "Summary for key=${winner.id}, count =${suppressedCount[winner.id]}")
                        return
                    }
                } else {
                    //Resetting throttle timer and count
                    lastAllowed[winner.id] = now
                    suppressedCount[winner.id] = 0
                    notificationManager.cancel(winner.id.toInt()) //Remove summary notif if still there
                }
            }
        }

        //These logs don't fire because ALLOW returns
//        Log.d("NotifListener", "Notification from: " + sbn.packageName)
//        Log.d("NotifListener", "Title: " + title + "\nText: " + text)
//        val n = sbn.notification
//        Log.d("NotifListener", "channel=${n.channelId} category=${n.category} shortcut=${n.shortcutId} group=${n.group} isSummary=${(n.flags and Notification.FLAG_GROUP_SUMMARY) != 0}")
//        Log.d("NotifListener", "conversation_title=${n.extras.getString(Notification.EXTRA_CONVERSATION_TITLE)} is_group_conversation=${n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)}")
    }
}