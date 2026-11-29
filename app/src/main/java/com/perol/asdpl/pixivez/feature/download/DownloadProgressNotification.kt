package com.perol.asdpl.pixivez.feature.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ketch.DownloadModel
import com.ketch.Ketch
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.feature.download.DownloadManagerActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

internal class DownloadProgressNotification(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val notificationManager = NotificationManagerCompat.from(appContext)

    fun observe(
        ketch: Ketch,
        scope: CoroutineScope,
    ) {
        createChannel()
        scope.launch {
            combine(
                appSettings.downloadProgressNotificationChanges,
                ketch.observeDownloadsByStatuses(
                    listOf(Status.QUEUED, Status.STARTED, Status.PROGRESS),
                ),
            ) { enabled, activeDownloads ->
                if (enabled) activeDownloads else emptyList()
            }.collect(::showActiveDownloads)
        }
    }

    private fun showActiveDownloads(activeDownloads: List<DownloadModel>) {
        val progress = aggregateDownloadProgress(activeDownloads.map(DownloadModel::progress))
        if (progress == null) {
            notificationManager.cancel(NOTIFICATION_ID)
            return
        }
        if (!canPostNotifications()) return

        val intent =
            Intent(appContext, DownloadManagerActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val contentIntent =
            PendingIntent.getActivity(
                appContext,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(appContext, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notifications_black)
                .setContentTitle(appContext.getString(R.string.download_progress))
                .setContentIntent(contentIntent)
                .setProgress(100, progress, false)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .build()

        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun canPostNotifications(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            appContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }

        return notificationManager.areNotificationsEnabled() &&
            (
                Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                    notificationManager
                        .getNotificationChannel(CHANNEL_ID)
                        ?.importance
                        ?.let { it > NotificationManager.IMPORTANCE_NONE } == true
            )
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    appContext.getString(R.string.download_progress),
                    NotificationManager.IMPORTANCE_LOW,
                )
            appContext
                .getSystemService(NotificationManager::class.java)
                .createNotificationChannel(channel)
        }
    }

    private companion object {
        const val CHANNEL_ID = "download_progress"
        const val NOTIFICATION_ID = 1001
    }
}

internal fun aggregateDownloadProgress(percentages: List<Int>): Int? {
    if (percentages.isEmpty()) return null
    return (percentages.sumOf { it.coerceIn(0, 100).toLong() } / percentages.size).toInt()
}
