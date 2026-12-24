// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.yesd3v.yesify.BuildConfig
import com.yesd3v.yesify.R
import com.yesd3v.yesify.ui.MainActivity

/**
 * Hears from Android's installer: it may need the user to confirm (the first update, or before
 * Android 12), or it failed. Also runs once Yesify has been replaced by the new version, to say so
 * and reopen it.
 */
class UpdateReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STATUS = "com.yesd3v.yesify.UPDATE_STATUS"
        /** The same for Yield, the app that Yesify is now. */
        const val ACTION_MOVE = "com.yesd3v.yesify.MOVE_STATUS"
        /** On the intent that reopens Yesify after an update; clears the "updated" notification. */
        const val EXTRA_UPDATED = "yesify.updated"
        const val NOTIFICATION_ID = 3001
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STATUS -> when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> question(intent)?.let { Updater.awaitUser(context, it) }
                PackageInstaller.STATUS_SUCCESS -> Unit // Yesify is being replaced; MY_PACKAGE_REPLACED follows
                PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.installFailed(context, "The update was cancelled.")
                else -> Updater.installFailed(context, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android couldn't install the update.")
            }
            ACTION_MOVE -> MoveToYield.heard(context, intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE), question(intent), intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
            Intent.ACTION_MY_PACKAGE_REPLACED -> updated(context)
        }
    }

    @Suppress("DEPRECATION")
    private fun question(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)

    private fun updated(context: Context) {
        val open = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(EXTRA_UPDATED, true)
        notify(context, open)

        // Updated from inside Yesify a moment ago: open the new version. If Android doesn't allow it
        // from the background, the notification above stays, and a tap opens it.
        val marker = Updater.reopenMarker(context)
        val started = marker.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull()
        marker.delete()
        if (started != null && System.currentTimeMillis() - started < 15 * 60_000) runCatching { context.startActivity(open) }
    }

    /** "Yesify is up to date": a tap opens the new version. */
    private fun notify(context: Context, open: Intent) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.deleteNotificationChannel("updates") // the old, quieter channel
        nm.createNotificationChannel(NotificationChannel("updated", "Updates", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Says when Yesify has updated itself"
        })
        val tap = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, "updated")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Yesify is up to date")
            .setContentText("Updated to ${BuildConfig.VERSION_NAME}. Tap to open.")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) } // no permission: nothing shown
    }
}
