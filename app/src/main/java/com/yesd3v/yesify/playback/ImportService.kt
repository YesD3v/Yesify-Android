// SPDX-FileCopyrightText: 2026 YesD3v
// SPDX-License-Identifier: GPL-3.0-only

package com.yesd3v.yesify.playback

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.yesd3v.yesify.R
import com.yesd3v.yesify.data.ImportJob
import com.yesd3v.yesify.data.ImportResult
import com.yesd3v.yesify.data.Importer
import com.yesd3v.yesify.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.sample
import kotlinx.coroutines.launch

/**
 * Keeps Spotify imports running while Yesify is in the background, with their progress in a quiet
 * notification. It stops on its own once the last import is done.
 */
class ImportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var collector: kotlinx.coroutines.Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        channels(this)
        ServiceCompat.startForeground(this, PROGRESS_ID, progress(Importer.jobs.value), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        collector?.cancel()
        collector = scope.launch {
            Importer.jobs.sample(500).collect { jobs ->
                if (jobs.isEmpty()) {
                    ServiceCompat.stopForeground(this@ImportService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else if (canNotify(this@ImportService)) {
                    NotificationManagerCompat.from(this@ImportService).notify(PROGRESS_ID, progress(jobs))
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun progress(jobs: List<ImportJob>): android.app.Notification {
        val total = jobs.sumOf { it.total }
        val done = jobs.sumOf { it.done }
        val title = when {
            jobs.size > 1 -> "Importing ${jobs.size} playlists from Spotify"
            jobs.firstOrNull()?.name != null -> "Importing “${jobs[0].name}”"
            else -> "Importing from Spotify"
        }
        return NotificationCompat.Builder(this, CHANNEL_PROGRESS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(if (total > 0) "Finding songs on YouTube Music · $done of $total" else "Reading from Spotify…")
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openApp(this, null))
            .build()
    }

    companion object {
        private const val CHANNEL_PROGRESS = "imports"
        private const val CHANNEL_DONE = "imports_done"
        private const val PROGRESS_ID = 2001
        /** MainActivity opens the Library item with this id. */
        const val EXTRA_OPEN = "yesify.open"

        private fun channels(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CHANNEL_PROGRESS, "Import progress", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CHANNEL_DONE, "Finished imports", NotificationManager.IMPORTANCE_DEFAULT))
        }

        private fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

        private fun openApp(context: Context, itemId: String?): PendingIntent = PendingIntent.getActivity(
            context, itemId?.hashCode() ?: 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).apply { itemId?.let { putExtra(EXTRA_OPEN, it) } },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        /** "Import finished": tapping it opens the playlist. Failures say why. Songs just play, so they get none. */
        fun notifyResult(context: Context, result: ImportResult) {
            if (!canNotify(context)) return
            channels(context)
            val b = NotificationCompat.Builder(context, CHANNEL_DONE).setSmallIcon(R.drawable.ic_notification).setAutoCancel(true)
            when (result) {
                is ImportResult.Saved -> b.setContentTitle("Import finished")
                    .setContentText("“${result.item.title}” is in your Library · ${result.item.tracks?.size ?: 0} songs" +
                        if (result.missing > 0) " (${result.missing} not found)" else "")
                    .setContentIntent(openApp(context, result.item.id))
                is ImportResult.Failed -> b.setContentTitle("Couldn't import ${result.name?.let { "“$it”" } ?: "from Spotify"}")
                    .setContentText(result.message)
                    .setContentIntent(openApp(context, null))
                is ImportResult.Song -> return
            }
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(result.key.hashCode(), b.build())
        }
    }
}
