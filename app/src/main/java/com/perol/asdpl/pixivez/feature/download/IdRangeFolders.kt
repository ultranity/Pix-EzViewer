package com.perol.asdpl.pixivez.feature.download

import android.annotation.SuppressLint
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.data.storage.isSavedPicture
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import timber.log.Timber

/** Moving the root file [name] into the folder [folder]. */
internal data class FolderMove(
    val name: String,
    val document: String,
    val folder: String,
)

/**
 * Pictures directly in the download root whose names the save format or pixiv's own form recognised, each to its
 * work-ID folder. Files in folders (R-18, artist, ugoira) and unrecognised or guessed names stay where they are.
 */
internal fun planIdRangeMoves(rootFiles: List<IndexRecord>): List<FolderMove> =
    rootFiles
        .mapNotNull { file ->
            val picture = file.picture?.takeUnless { it.guessed }
            if (picture == null || '/' in file.path || !isSavedPicture(file.path)) {
                null
            } else {
                FolderMove(file.path, file.document, idRangeFolder(picture.pid))
            }
        }.sortedBy { it.name }

/** Organizes root pictures into work-ID folders in the background, reporting progress in a notification. */
internal object IdRangeFolders {
    private const val CHANNEL_ID = "download_organize"
    private const val NOTIFICATION_ID = 1002
    private const val PROGRESS_STEP = 50

    @Volatile private var job: Job? = null

    @RequiresApi(Build.VERSION_CODES.N)
    fun start(moves: List<FolderMove>) {
        if (job?.isActive == true || moves.isEmpty()) return
        val app = PxEZApp.instance
        createLowNotificationChannel(app, CHANNEL_ID, R.string.organize_id_folders)
        job =
            app.applicationScope.launch(Dispatchers.IO) {
                var moved = 0
                var failed = 0
                moves.forEachIndexed { index, move ->
                    if (index % PROGRESS_STEP == 0) notify(index, moves.size)
                    try {
                        Storage.moveIntoFolder(move.name, move.document, move.folder)
                        moved++
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        failed++
                        Timber.tag("Storage").w(e, "Cannot move %s", move.name)
                    }
                }
                val result = app.getString(R.string.organize_id_folders_done, moved, failed)
                notify(moves.size, moves.size, result)
                Toasty.show(result)
            }
    }

    // Permission and channel state are checked by canPostNotifications.
    @SuppressLint("MissingPermission")
    private fun notify(
        done: Int,
        total: Int,
        result: String? = null,
    ) {
        val app = PxEZApp.instance
        if (!canPostNotifications(app, CHANNEL_ID)) return
        val builder =
            NotificationCompat
                .Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notifications_black)
                .setOnlyAlertOnce(true)
        if (result == null) {
            builder
                .setContentTitle(app.getString(R.string.organize_id_folders_progress))
                .setProgress(total, done, false)
                .setOngoing(true)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        } else {
            builder
                .setContentTitle(app.getString(R.string.organize_id_folders))
                .setContentText(result)
                .setAutoCancel(true)
        }
        NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, builder.build())
    }
}
