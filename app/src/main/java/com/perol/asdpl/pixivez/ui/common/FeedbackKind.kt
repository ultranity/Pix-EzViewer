package com.perol.asdpl.pixivez.ui.common

import android.content.Context
import androidx.annotation.StringRes
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.appSettings

internal enum class FeedbackKind {
    DownloadQueued,
    DownloadSaved,
    Bookmark,
    Follow,
    Clipboard,
    Comment,
    ;

    fun isEnabled(settings: AppSettings): Boolean =
        when (this) {
            DownloadQueued -> settings.remindDownloadQueued
            DownloadSaved -> settings.remindDownloadSaved
            Bookmark -> settings.remindBookmark
            Follow -> settings.remindFollow
            Clipboard -> settings.remindClipboard
            Comment -> settings.remindComment
        }

    fun show(display: () -> Unit) {
        if (isEnabled(appSettings)) display()
    }

    fun toast(
        @StringRes message: Int,
        context: Context = PxEZApp.instance,
    ) = show { Toasty.show(message, context = context) }
}
