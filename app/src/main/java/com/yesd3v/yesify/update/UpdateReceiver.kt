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
 * Android 12), or it failed. Also runs once Yesify has been replaced by the new version, to say so.
 */
class UpdateReceiver : BroadcastReceiver() {
    companion object {
        const val ACTION_STATUS = "com.yesd3v.yesify.UPDATE_STATUS"
    }

    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STATUS -> when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                    confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                PackageInstaller.STATUS_SUCCESS -> Unit // Yesify is being replaced; MY_PACKAGE_REPLACED follows
                PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.installFailed("The update was cancelled.")
                else -> Updater.installFailed(intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Android couldn't install the update.")
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> updated(context)
        }
    }

    /** "Yesify updated": a tap opens the new version (Android doesn't let it reopen on its own). */
    private fun updated(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("updates", "Updates", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, "updates")
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Yesify is up to date")
            .setContentText("Updated to ${BuildConfig.VERSION_NAME}. Tap to open.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(3001, n) } // no permission: nothing shown
    }
}
