package com.example.notifycontrol

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Parcelable
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.core.os.BundleCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val DIGEST_CHANNEL_ID = "digest_channel"

class NotificationListener : NotificationListenerService() {

    private val notificationManager by lazy {
        getSystemService(NotificationManager::class.java)
    }
    private val lastAllowed = mutableMapOf<Long, Long>() //Map for key, time for last time a notif went through
    private val suppressedCount = mutableMapOf<Long, Int>() //Map for counting amount of blocked notif per sender
    private val snapshots = mutableMapOf<Long, Snapshot>() //Keyed by rule id
    private val quietRules = mutableSetOf<Long>()

    //Values for Seen Sources
    private val seenDao by lazy { AppDatabase.get(applicationContext).seenSourceDao() }
    private val lastRecorded = mutableMapOf<String, Long>()
    private val recordIntervalMs = 5 * 60_000L

    //Records notification sources in seenSources
    private fun record(info: NotifInfo, label: String?) {
        if (info.conversationId == null && info.senderName == null) return //Nothing useful to remember

        val key = buildSeenKey(info.packageName, info.conversationId, info.senderName)
        val now = System.currentTimeMillis()
        if (now - (lastRecorded[key] ?: 0L) < recordIntervalMs) return
        lastRecorded[key] = now

        scope.launch {
            val row = SeenSource(
                packageName = info.packageName,
                conversationId = info.conversationId,
                conversationLabel = label,
                senderName = info.senderName,
                lastSeen = now
            )
            if (seenDao.insertIfNew(row) == -1L) seenDao.touch(key, now, label) //If row exists already, update it instead
        }
    }

    //Function wrapper for debug logs
    private fun debugLog(message: String) { if (BuildConfig.DEBUG) Log.d("NotifDebug", message) }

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

        notificationManager.deleteNotificationChannel("test_channel") //deleting old test channel

        //Create notification channel
        val digestChannel = NotificationChannel(
            DIGEST_CHANNEL_ID,
            "Summaries",
            NotificationManager.IMPORTANCE_LOW
        ).apply { description = "Summaries of notifications that NotifyControl suppressed" }
        notificationManager.createNotificationChannel(digestChannel)

        //Get the ruleDao from AppDatabase.kt
        val rDao = AppDatabase.get(applicationContext).ruleDao()
        loadJob?.cancel() //Prevents two collectors from running
        loadJob = scope.launch { //Launch starts a coroutine
            seenDao.pruneOlderThan(System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000) //Deletes sources older than 30 days

            rDao.observeAll() //Observe a change in the table (DAO)
                .catch {e -> Log.e("NotifListener", "Failed to load rules", e)} //Error catch
                .collect {list -> //Collect runs each time Flow emits a list
                    withContext(Dispatchers.Main) { //Checking if throttle rules were changed, reset interval if so
                        val before = rules.associateBy { it.id }

                        for (rule in list) {
                            val old = before[rule.id] ?: continue
                            if (old.enabled != rule.enabled || old.intervalMs != rule.intervalMs || old.overflowMode != rule.overflowMode) {
                                resetThrottleState(rule.id)
                            }
                        }
                        for (id in before.keys - list.map { it.id }.toSet()) {
                            resetThrottleState(id) //Rule was deleted
                        }
                    }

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
        val n = sbn.notification
        val msgs = BundleCompat.getParcelableArray(n.extras, Notification.EXTRA_MESSAGES, Parcelable::class.java)
        debugLog("pkg=${sbn.packageName} channel=${n.channelId} shortcut=${n.shortcutId} " +
                "isGroup=${n.extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)} " +
                "convTitle=${n.extras.getString(Notification.EXTRA_CONVERSATION_TITLE)} " +
                "title=${n.extras.getString(Notification.EXTRA_TITLE)} " +
                "flags=${n.flags} msgCount=${msgs?.size}")

        if (sbn.packageName == packageName) {return} //Prevents infinite recursion
        if (sbn.isOngoing) {return} //Ignores ongoing notifs e.g. music player, running timer, file download, "App doing work in background", etc.
        if (n.extras.getInt(Notification.EXTRA_PROGRESS_MAX) > 0) {return} //Extra check for notifs with progress bars

        val title = sbn.notification.extras.getString(Notification.EXTRA_TITLE) //Notif title (e.g. person's phone number)
        if (title == null) {return} //NOTE: App-level rules without a title might need to be let through, maybe edit later

        val text = sbn.notification.extras.getString(Notification.EXTRA_TEXT) //Notif content

        val info = extractInfo(sbn)

        // Group chat summary notifs get recorded as seenSource but ignored by rules
        if ((sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
            record(info.copy(senderName = null), label = title)
            return
        }

        //Record as a SeenSource
        record(info, label = null)

        val now = System.currentTimeMillis()

        debugLog(info.toString())

        //Find best matching rule, return if found none
        val winner = rules
            .filter {it.enabled}
            .filter {it.expiresAt == null || now < it.expiresAt}
            .filter{matches(it, info)}
            .maxByOrNull {specificity(it)}
        Log.d("NotifListener", "Notif Action: ${winner?.action?: "NOT FOUND"}")
        if (winner == null) return

        //Take the appropriate action based on rule
        when (winner.action) {
            //Allow rule returns without cancelling (posts notif normally)
            Action.ALLOW -> return
            Action.MUTE -> {
                //Cancels notif if time is up or if expiresAt is null (set to forever) (filtered for this during match)
                cancelNotification(sbn.key)
            }
            Action.THROTTLE -> {

                val last = lastAllowed[winner.id]?: 0L //Using winner.id for now, maybe change later

                //If time isn't up yet, cancel completely for DROP overflow mode, summarize for SUMMARIZE mode
                if (now - last < (winner.intervalMs ?: return)) {
                    Log.d("NotifListener", "Throttle Notif Suppressed, throttled key=${sbn.key}")
                    cancelNotification(sbn.key)

                    if (winner.overflowMode == OverflowMode.DROP) {
                        if (winner.id in quietRules) return
                        val snap = snapshots[winner.id]
                        if (snap != null && snap.notifKey == sbn.key) {
                            val remaining = (winner.intervalMs ?:return) - (now - last)
                            postHeldCopy(winner.id.toInt(), snap, remaining.coerceAtLeast(1_000L))
                        }
                        return
                    }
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
                        val replacement = NotificationCompat.Builder(this, DIGEST_CHANNEL_ID) // Summary notifications go to the digest_channel
                            .setSmallIcon(android.R.drawable.ic_dialog_info)
                            .setContentTitle("Summary")
                            .setContentText("${suppressedCount[winner.id]} more from $summaryName")
                            .setContentIntent(sbn.notification.contentIntent) //NOTE: tapping summary notif opens whichever chat triggered last suppression, app-level specificity will be weird, perhaps edit later
                            .setSilent(true)
                            .setAutoCancel(true) //Remove the notification when user taps it
                            .setLargeIcon(appIconBitmap(sbn.packageName))
                            .build()

                        notificationManager.notify(winner.id.toInt(), replacement)
                        Log.d("NotifListener", "Summary for key=${winner.id}, count =${suppressedCount[winner.id]}")
                        return
                    }
                } else {
                    //Resetting throttle timer and count
                    Log.d("NotifListener", "Throttle Notif Allowed, throttled key=${sbn.key}")
                    lastAllowed[winner.id] = now
                    quietRules.remove(winner.id)
                    suppressedCount[winner.id] = 0
                    if (winner.overflowMode == OverflowMode.DROP) {
                        snapshots[winner.id] = Snapshot(sbn.key, title, text, sbn.notification.contentIntent, sbn.packageName)
                    }
                    notificationManager.cancel(winner.id.toInt()) //Remove summary notif if still there
                }
            }
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification, rankingMap: RankingMap, reason: Int) {
        Log.d("NotifListener", "removed reason=$reason")

        if (reason == REASON_LISTENER_CANCEL || reason == REASON_LISTENER_CANCEL_ALL) return //Ignore everything after this if this listener canceled the notif

        //Delete snapshot if user dismisses/taps OUR copy so the next drop doesn't repost it
        if (sbn.packageName == packageName) {
            val ruleId = sbn.id.toLong()
            val isDrop = rules.find { it.id == ruleId }?.overflowMode == OverflowMode.DROP

            when (reason) {
                REASON_CLICK -> { //User tapped notif: next message passes normally
                    snapshots.remove(ruleId)
                    suppressedCount[ruleId] = 0
                    lastAllowed.remove(ruleId)
                    quietRules.remove(ruleId)
                }
                REASON_CANCEL, REASON_CANCEL_ALL, REASON_GROUP_SUMMARY_CANCELED -> { //User dismissed notif: DROP cancels all future notifs until next interval, summary keeps summarizing
                    snapshots.remove(ruleId)
                    if (isDrop) {
                        quietRules.add(ruleId)
                    } else {
                        suppressedCount[ruleId] = 0
                        lastAllowed.remove(ruleId)
                    }
                }
            }
            return
        }

        //User dismissed/read ORIGINAL before any drop, clear state so next message passes
        val ruleId = snapshots.filterValues { it.notifKey == sbn.key }.keys.firstOrNull() ?: return //Gives only DROP rules because only DROP rules get snapshotted
        snapshots.remove(ruleId)
        notificationManager.cancel(ruleId.toInt()) //Copy is stale

        val rule = rules.find { it.id == ruleId }
        if (rule?.overflowMode != OverflowMode.DROP) return //Stale snapshot from edited or deleted rule

        when (reason) {
            REASON_CANCEL, REASON_CANCEL_ALL, REASON_GROUP_SUMMARY_CANCELED -> quietRules.add(ruleId) //Rule dismissed, keep quiet for remainder of interval
            else -> {
                lastAllowed.remove(ruleId) //User has seen it, so the next one may pass
                quietRules.remove(ruleId)
            }
        }
    }

    private fun postHeldCopy(id: Int, snap: Snapshot, timeoutMs: Long) {
        val copy = NotificationCompat.Builder(this, DIGEST_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info) //change it to original app icon somehow
            .setContentTitle(snap.title)
            .setContentText(snap.text)
            .setContentIntent(snap.contentIntent)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setTimeoutAfter(timeoutMs)
            .setLargeIcon(appIconBitmap(snap.packageName))
            .build()
        notificationManager.notify(id, copy)
    }

    private val iconCache = mutableMapOf<String, Bitmap?>()
    private fun appIconBitmap(pkg: String): Bitmap? =
        iconCache.getOrPut(pkg) {
            try {
                packageManager.getApplicationIcon(pkg).toBitmap(128,128)
            } catch (e: PackageManager.NameNotFoundException) {
                null
            }
        }

    //Helper resets values for throttle
    private fun resetThrottleState(ruleId: Long) {
        lastAllowed.remove(ruleId)
        suppressedCount.remove(ruleId)
        snapshots.remove(ruleId)
        quietRules.remove(ruleId)
        notificationManager.cancel(ruleId.toInt())   //Remove a leftover summary or silent copy
    }
}

//Snapshots of allowed notifications
data class Snapshot(
    val notifKey: String, //The allowed notification's key
    val title: String,
    val text: String?,
    val contentIntent: PendingIntent?, //What tapping the notif would do
    val packageName: String //For the icon
)