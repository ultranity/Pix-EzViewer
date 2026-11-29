package com.perol.asdpl.pixivez.feature.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ketch.DownloadModel
import com.ketch.Status
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

internal class DownloadProgressNotification(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val notificationManager = NotificationManagerCompat.from(appContext)

    fun observe(
        queue: Flow<List<DownloadModel>>,
        scope: CoroutineScope,
    ) {
        createChannel()
        val active = setOf(Status.QUEUED, Status.STARTED, Status.PROGRESS)
        scope.launch {
            combine(appSettings.downloadProgressNotificationChanges, queue) { enabled, downloads ->
                if (enabled) downloads.filter { it.status in active } else emptyList()
            }.distinctUntilChanged()
                .collect(::showActiveDownloads)
        }
    }

    private fun showActiveDownloads(activeDownloads: List<DownloadModel>) {
        val progress = aggregateDownloadProgress(activeDownloads.map(DownloadModel::progress))
        if (progress == null) {
            notificationManager.cancel(NOTIFICATION_ID)
            return
        }
        if (!canPostNotifications(appContext, CHANNEL_ID)) return

        val intent =
            DownloadManagerActivity
                .intentFor(appContext, DownloadManagerActivity.Tab.QUEUE)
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

    private fun createChannel() = createLowNotificationChannel(appContext, CHANNEL_ID, R.string.download_progress)

    private companion object {
        const val CHANNEL_ID = "download_progress"
        const val NOTIFICATION_ID = 1001
    }
}

internal fun aggregateDownloadProgress(percentages: List<Int>): Int? {
    if (percentages.isEmpty()) return null
    return (percentages.sumOf { it.coerceIn(0, 100).toLong() } / percentages.size).toInt()
}

internal fun canPostNotifications(
    context: Context,
    channelId: String,
): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        return false
    }
    val notificationManager = NotificationManagerCompat.from(context)
    return notificationManager.areNotificationsEnabled() &&
        (
            Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                notificationManager
                    .getNotificationChannel(channelId)
                    ?.importance
                    ?.let { it > NotificationManager.IMPORTANCE_NONE } == true
        )
}

internal fun createLowNotificationChannel(
    context: Context,
    channelId: String,
    @StringRes name: Int,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(channelId, context.getString(name), NotificationManager.IMPORTANCE_LOW))
    }
}
