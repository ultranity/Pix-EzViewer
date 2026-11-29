package com.perol.asdpl.pixivez.feature.search

import android.content.ClipboardManager
import android.content.Context
import androidx.core.content.getSystemService
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PixivTarget
import com.perol.asdpl.pixivez.app.parsePixivTarget
import com.perol.asdpl.pixivez.data.appSettings

internal data class SearchClipboard(
    val text: String,
    val target: PixivTarget?,
)

internal fun Context.detectSearchClipboard(): SearchClipboard? {
    if (!appSettings.checkClipboard) return null
    val clip = getSystemService<ClipboardManager>()?.primaryClip ?: return null
    if (clip.itemCount == 0) return null
    val text = clip.getItemAt(0).let { it.text?.toString() ?: it.uri?.toString() }?.trim() ?: return null
    clipboardTarget(text)?.let { return SearchClipboard(text, it) }
    if (text.length > 200) return null
    for (part in text.split(Regex("""\s+"""))) {
        parsePixivTarget(part)?.let { return SearchClipboard(part, it) }
    }
    val item =
        Regex("""\d{7,9}""").find(text)?.value
            ?: Regex(getString(R.string.check_clipboard_policy))
                .find(text)
                ?.groupValues
                ?.last()
                ?.trim()
            ?: return null
    return SearchClipboard(item, null)
}

internal fun clipboardTarget(text: String): PixivTarget? =
    parsePixivTarget(text) ?: text.toIntOrNull()?.takeIf { it > 0 }?.let(PixivTarget::Work)
