package com.perol.asdpl.pixivez.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.ui.common.FeedbackKind

/**
 * Origin:https://github.com/RikkaW/SearchByImage.git
 *
 *
 * Created by Rikka on 2015/12/18.
 */
object ClipBoardUtil {
    fun putTextIntoClipboard(
        context: Context,
        text: String,
        label: String = "copy text",
        sensitive: Boolean = false,
    ) {
        val clipboardManager =
            context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipData = ClipData.newPlainText(label, text)
        if (sensitive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clipData.description.extras =
                PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        clipboardManager.setPrimaryClip(clipData)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            FeedbackKind.Clipboard.toast(R.string.feedback_copied, context = context)
        }
    }

    fun getClipboardContent(context: Context): String? {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val data = cm.primaryClip
        if (data != null && data.itemCount > 0) {
            val item = data.getItemAt(0)
            if (item != null) {
                val sequence = item.coerceToText(context)
                if (sequence != null) {
                    return sequence.toString()
                }
            }
        }
        return null
    }
}
