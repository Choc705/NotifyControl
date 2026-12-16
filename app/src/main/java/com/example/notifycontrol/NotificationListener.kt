package com.example.notifycontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.pm.PackageManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

class NotificationListener : NotificationListenerService() {

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }
    private val mutedSenders = emptySet<String>() //Hard coded set of muted notif senders e.g. phone numbers --> change to setOf(...) later
    private val lastAllowed = mutableMapOf<Long, Long>() //Map for key, time for last time a notif went through
    private val suppressedCount = mutableMapOf<Long, Int>() //Map for counting amount of blocked notif per sender

    //Sets up a coroutine scope and background job to collect Flow from DAO
    //Dispatchers.IO is thread pool meant for disk and network work
    //SupervisorJob means one failed coroutine doesn't cancel the others
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var loadJob: Job? = null

    //The collector thread takes from DAO Flow when table is updated, then overwrites rules for the main thread to read
    //List is read only, completely replacing rather than modifying so there's no race with half updated list
    @Volatile //Volatile = multiple threads may read this variable
    private var rules: List<Rule> = emptyList()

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

        //Get the ruleDao from AppDatabase.kt
        val dao = AppDatabase.get(applicationContext).ruleDao()
        loadJob?.cancel() //Prevents two collectors from running
        loadJob = scope.launch { //Launch starts a coroutine
            if (dao.count() == 0) { //No UI so adding hard coded rules for now
                Log.d("NotifListener", "Table was empty, seeding default rules")
                dao.insert(Rule(action = Action.THROTTLE, packageName = "com.google.android.apps.messaging", senderName = "(650) 555-1212", intervalMs = 10_000L, overflowMode = OverflowMode.SUMMARIZE))
                dao.insert(Rule(action = Action.MUTE, packageName = "com.google.android.apps.messaging"))
            }
            dao.observeAll() //Observe a change in the table (DAO)
                .catch {e -> Log.e("NotifListener", "Failed to load rules", e)} //Error catch
                .collect {list -> //Collect runs each time Flow emits a list
                    rules = list //Sets local rules list to whatever Flow gives
                    Log.d("NotifListener", "Loaded ${list.size} rules")
                }
        }
    }

    //Destructor so that scope coroutine stops as well
    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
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