package com.perol.asdpl.pixivez.ui.common

import android.content.Context
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.View
import androidx.annotation.StringRes
import com.google.android.material.snackbar.Snackbar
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

    fun snackbar(text: CharSequence) = show { Snackbars.show(text) }
}

/** A page with controls at the bottom (bottom bar, sheet, floating button) that app-wide Snackbars must stay above. */
internal interface SnackbarAnchor {
    /** The view a Snackbar sits above right now, or null for the bottom of the page. */
    fun snackbarAnchor(): View?
}

/** Snackbars for results that arrive away from any view, such as a finished bookmark or follow request. */
internal object Snackbars {
    private val mainHandler = Handler(Looper.getMainLooper())

    /** A Snackbar on the page in front, above its [SnackbarAnchor]; null while no page is in front. Main thread only. */
    fun make(
        text: CharSequence,
        duration: Int = Snackbar.LENGTH_SHORT,
    ): Snackbar? {
        val activity = PxEZApp.instance.resumedActivity ?: return null
        val content = activity.findViewById<View>(android.R.id.content) ?: return null
        return Snackbar.make(content, text, duration).apply {
            // A bar slid off screen stays "shown"; only anchor to one that is really on screen.
            (activity as? SnackbarAnchor)?.snackbarAnchor()?.takeIf { it.isShown && it.getGlobalVisibleRect(Rect()) }?.let(::setAnchorView)
        }
    }

    /** Shows [text] on the page in front, or as a Toast while the app is in the background. Any thread. */
    fun show(text: CharSequence) {
        mainHandler.post { make(text)?.show() ?: Toasty.show(text) }
    }
}
