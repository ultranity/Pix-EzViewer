package com.perol.asdpl.pixivez.feature.download

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.lifecycle.ViewModel
import com.perol.asdpl.pixivez.base.RinkActivity

/** Runs a user-initiated save on IO once the activity has a usable download folder. */
fun Context.withDownloadRoot(action: suspend () -> Unit) {
    var owner = this
    while (owner is ContextWrapper && owner !is RinkActivity) {
        owner = owner.baseContext
    }
    (owner as RinkActivity).requestDownloadRoot(action)
}

internal class DownloadRootRequests : ViewModel() {
    val actions = ArrayDeque<suspend () -> Unit>()
    var picking = false
    var requestingNotifications = false
}

internal fun shouldRequestDownloadNotifications(
    sdkInt: Int,
    permissionGranted: Boolean,
    alreadyRequested: Boolean,
): Boolean = sdkInt >= Build.VERSION_CODES.TIRAMISU && !permissionGranted && !alreadyRequested
