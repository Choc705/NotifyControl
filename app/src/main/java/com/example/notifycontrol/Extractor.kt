package com.example.notifycontrol

import android.app.Notification
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.service.notification.StatusBarNotification
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.toBitmap

//Fills in NotifInfo
fun extractInfo(sbn: StatusBarNotification): NotifInfo {
    val n = sbn.notification
    val extras = n.extras

    val isGroup = extras.getBoolean(Notification.EXTRA_IS_GROUP_CONVERSATION)
    val conversationId = n.shortcutId ?: extras.getString(Notification.EXTRA_CONVERSATION_TITLE)

    //Extracting the latest sender in a group chat notif
    val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
    val latestSender = style?.messages?.lastOrNull()?.person?.name?.toString()
    val isMessaging = style != null || n.category == Notification.CATEGORY_MESSAGE //Checks if the notif is a message

    val senderName = when {
        latestSender != null -> latestSender
        isMessaging && !isGroup -> extras.getString(Notification.EXTRA_TITLE)
        else -> null
    }

    return NotifInfo(sbn.packageName, n.channelId, conversationId, senderName)
}

//Get phone's installed apps
data class InstalledApp(val packageName: String, val label: String)
fun getInstalledApps(context: Context): List<InstalledApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

    return pm.queryIntentActivities(intent, 0) //Returns every launchable activity matching the intent (every app launchable from the home screen)
        .map { InstalledApp(it.activityInfo.packageName, it.loadLabel(pm).toString()) } //loadLabel gets the actual name of the app instead of package name (e.g. "WhatsApp" vs. "com.whatsapp")
        .distinctBy { it.packageName } //Remove duplicates
        .filter { it.packageName != context.packageName } //Leaves out this app itself
        .sortedBy { it.label.lowercase() } //Orders alphabetically
}

fun loadAppIcon(context: Context, packageName: String): ImageBitmap? =
    try {
        context.packageManager
            .getApplicationIcon(packageName)
            .toBitmap(96, 96)
            .asImageBitmap()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }