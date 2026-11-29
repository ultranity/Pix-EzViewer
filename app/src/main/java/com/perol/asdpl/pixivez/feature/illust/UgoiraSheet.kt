package com.perol.asdpl.pixivez.feature.illust

import android.text.format.Formatter
import android.view.View
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.SheetUgoiraBinding
import com.perol.asdpl.pixivez.feature.download.UgoiraKey
import com.perol.asdpl.pixivez.feature.download.UgoiraResolution
import com.perol.asdpl.pixivez.feature.download.UgoiraStore
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.ugoiraResolutions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The detail page's ugoira sheet: a source picker, where cached sources carry a check and pixiv's ZIPs their size, over
 * play and save actions that use the picked source.
 */
internal object UgoiraSheet {
    fun show(
        activity: FragmentActivity,
        work: Illust,
        model: PictureXViewModel,
        anchor: View,
        selected: UgoiraResolution,
    ) {
        activity.lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) { UgoiraStore.cached(work.id) }
            val sheet = BottomSheetDialog(activity)
            val binding = SheetUgoiraBinding.inflate(activity.layoutInflater)
            // The work details of the picture long-press dialog, collapsed to a few lines until tapped.
            binding.ugoiraDetails.apply {
                text = work.toDetailString()
                setOnClickListener {
                    maxLines = if (maxLines == Int.MAX_VALUE) 3 else Int.MAX_VALUE
                }
            }
            val sources = binding.ugoiraSources
            val resolutions = ugoiraResolutions(work.width, work.height)
            val buttons =
                resolutions.associateWith { resolution ->
                    val button = activity.layoutInflater.inflate(R.layout.item_ugoira_source, sources, false) as MaterialButton
                    button.id = View.generateViewId()
                    button.text = activity.label(resolution)
                    if (resolution in cached) {
                        button.setIconResource(R.drawable.ic_done_black)
                        ViewCompat.setStateDescription(button, activity.getString(R.string.ugoira_cached))
                    }
                    sources.addView(button)
                    button
                }
            sources.check(buttons.getValue(selected.takeIf { it in resolutions } ?: UgoiraResolution.Large).id)

            fun picked() = buttons.entries.first { it.value.id == sources.checkedButtonId }.key

            fun addAction(
                @StringRes text: Int,
                @DrawableRes icon: Int,
                action: () -> Unit,
            ) {
                val button = activity.layoutInflater.inflate(R.layout.item_download_action, binding.ugoiraActions, false) as MaterialButton
                button.setText(text)
                button.setIconResource(icon)
                button.setOnClickListener {
                    sheet.dismiss()
                    action()
                }
                binding.ugoiraActions.addView(button)
            }

            addAction(R.string.play_ugoira, R.drawable.ic_action_play) { model.playUgoira(picked()) }
            addAction(R.string.save_zip, R.drawable.ic_action_download) {
                val resolution = picked()
                WorkActions.download(anchor, work, ActionSource.Detail, anchor) { Works.ugoiraDownload(work, resolution) }
            }
            addAction(R.string.encode_gif, R.drawable.ic_gallery) {
                val resolution = picked()
                WorkActions.download(anchor, work, ActionSource.Detail, anchor) { Works.ugoiraDownload(work, resolution, gif = true) }
            }
            addAction(R.string.savefirst, R.drawable.ic_menu_gallery) {
                WorkActions.download(anchor, work, ActionSource.Detail, anchor) { Works.imgD(work, 0) }
            }
            sheet.setContentView(binding.root)
            sheet.show()
            // Sizes follow when the server answers; originals would take a request per frame, so they have none.
            for ((resolution, button) in buttons) {
                sheet.lifecycleScope.launch {
                    val size = UgoiraStore.size(UgoiraKey(work.id, resolution), work.meta[0].original) ?: return@launch
                    button.text =
                        activity.getString(
                            R.string.ugoira_source_size,
                            activity.label(resolution),
                            Formatter.formatShortFileSize(activity, size),
                        )
                }
            }
        }
    }

    private fun FragmentActivity.label(resolution: UgoiraResolution) =
        when (resolution) {
            UgoiraResolution.Medium -> getString(R.string.ugoira_medium)
            UgoiraResolution.Large -> getString(R.string.ugoira_large)
            UgoiraResolution.Original -> getString(R.string.ugoira_original)
        }
}
