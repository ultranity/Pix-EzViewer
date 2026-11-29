package com.perol.asdpl.pixivez.base

import android.content.Context
import android.content.ContextWrapper
import androidx.lifecycle.ViewModel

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
}
