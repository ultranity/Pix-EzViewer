package com.perol.asdpl.pixivez.feature.illust.list

import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.CardCorner
import com.perol.asdpl.pixivez.data.CardDownloadStyle
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.ui.common.dp
import kotlin.math.roundToInt

internal class WorkCard(
    private val views: ViewIllustCardBinding,
) {
    private val context = views.root.context
    private val primary = MaterialColors.getColor(views.root, androidx.appcompat.R.attr.colorPrimary)
    private val highlight = MaterialColors.getColor(views.root, com.google.android.material.R.attr.colorTertiary)
    private val error = MaterialColors.getColor(views.root, androidx.appcompat.R.attr.colorError)
    private val selectionScrim =
        ColorUtils.setAlphaComponent(
            primary,
            96,
        )
    private val selectionCheckTint =
        ColorStateList.valueOf(
            MaterialColors.getColor(views.root, com.google.android.material.R.attr.colorOnPrimary),
        )
    private var style = CardStyle()
    private var placement: CardPlacement? = null
    private var downloadState: WorkDownloadState? = null

    init {
        views.content.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (placement != null && right - left != oldRight - oldLeft) updatePlacement()
        }
    }

    fun applyStyle(style: CardStyle) {
        if (this.style == style && placement != null) return
        this.style = style
        views.avatar.isVisible = style.avatarVisible
        views.bookmark.isVisible = style.bookmarkVisible
        views.downloadStatus.setBackgroundResource(if (style.bookmarkVisible) 0 else R.drawable.card_badge_background)
        views.title.isVisible = style.titleVisible
        views.authorName.isVisible = style.authorVisible
        views.authorName.setPadding(8.dp, if (style.titleVisible) 0 else 4.dp, 8.dp, 4.dp)
        placement = null
        updatePlacement()
        renderDownload(animate = false)
    }

    private fun updatePlacement() {
        val width = views.content.width
        val widthDp = if (width > 0) (width / context.resources.displayMetrics.density).toInt() else Int.MAX_VALUE
        val next = style.resolvePlacement(widthDp)
        if (placement == next) return
        placement = next
        val statusSize = next.statusSize.dp
        views.avatar.atCorner(style.avatarCorner, next.avatarSize.dp, CARD_INSET.dp)
        views.bookmark.atCorner(style.bookmarkCorner, statusSize, next.statusInset.dp)
        views.bookmark.iconSize = (statusSize * 0.6f).roundToInt()
        views.downloadStatus.atCorner(style.bookmarkCorner, statusSize, next.statusInset.dp)
        views.downloadRing.indicatorSize = statusSize
        views.downloadCheck.updateLayoutParams<FrameLayout.LayoutParams> {
            gravity = if (style.bookmarkVisible) Gravity.BOTTOM or Gravity.END else Gravity.CENTER
        }
        views.count.atCorner(next.countCorner, horizontalInset = CARD_INSET.dp, verticalInset = next.countInset.dp)
        views.image.updateLayoutParams<ConstraintLayout.LayoutParams> {
            matchConstraintMinHeight = next.imageMinHeight.dp
        }
    }

    fun bindText(
        title: String,
        author: String,
    ) {
        views.title.text = title
        views.authorName.text = author
        views.root.contentDescription = title
        views.avatar.contentDescription = author
    }

    fun bindActions(
        bookmarked: Boolean,
        followed: Boolean,
    ) {
        views.bookmark.setIconResource(if (bookmarked) R.drawable.ic_love_mono else R.drawable.ic_love_outline)
        views.bookmark.isChecked = bookmarked
        ViewCompat.setStateDescription(
            views.bookmark,
            context.getString(if (bookmarked) R.string.bookmarked else R.string.not_bookmarked),
        )
        views.avatar.strokeColor = ColorStateList.valueOf(if (followed) highlight else primary)
    }

    fun bindSelection(selected: Boolean) {
        views.selectionOverlay.isVisible = selected
        if (selected) {
            views.selectionOverlay.setBackgroundColor(selectionScrim)
            views.selectionCheck.imageTintList = selectionCheckTint
        }
    }

    fun bindDownload(
        state: WorkDownloadState?,
        animate: Boolean = false,
    ) {
        if (state == downloadState) return
        downloadState = state
        renderDownload(animate)
    }

    private fun renderDownload(animate: Boolean) {
        val state = downloadState
        val ring = views.downloadRing
        val done = state == WorkDownloadState.Done
        val showRing = state != null && style.downloadStyle == CardDownloadStyle.RING
        // A full ring around the bookmark button already says "downloaded"; the check is only
        // needed when there is no such ring.
        val showCheck = done && !(showRing && style.bookmarkVisible)
        val wasChecked = views.downloadCheck.isVisible

        // Keep the constraints in the layout when the indicator is hidden.
        views.downloadStatus.visibility = if (showRing || showCheck) View.VISIBLE else View.INVISIBLE
        val indeterminate = state == WorkDownloadState.Queued
        if (ring.isIndeterminate != indeterminate) {
            ring.isVisible = false
            ring.isIndeterminate = indeterminate
        }
        ring.isVisible = showRing
        if (!indeterminate) {
            val progress =
                when (state) {
                    is WorkDownloadState.Running -> (state.progress * ring.max).roundToInt()
                    WorkDownloadState.Done, WorkDownloadState.Failed -> ring.max
                    else -> 0
                }
            ring.setProgressCompat(progress, showRing && animate)
        }
        if (showRing) {
            ring.setIndicatorColor(
                when (state) {
                    WorkDownloadState.Done -> highlight
                    WorkDownloadState.Failed -> error
                    else -> primary
                },
            )
        }

        if (showCheck != wasChecked) {
            views.downloadCheck.apply {
                animate().cancel()
                isVisible = showCheck
                alpha = 1f
                if (showCheck && animate) {
                    alpha = 0f
                    animate()
                        .alpha(1f)
                        .setDuration(180)
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
            }
        }
        val description =
            when {
                done -> context.getString(R.string.downloaded)
                !showRing -> null
                state == WorkDownloadState.Queued -> context.getString(R.string.card_download_queued)
                state == WorkDownloadState.Failed -> context.getString(R.string.card_download_failed)
                state is WorkDownloadState.Running -> context.getString(R.string.card_download_running, (state.progress * 100).roundToInt())
                else -> null
            }
        ViewCompat.setStateDescription(views.root, description)
    }

    private fun View.atCorner(
        corner: CardCorner,
        size: Int? = null,
        horizontalInset: Int,
        verticalInset: Int = CARD_INSET.dp,
    ) = updateLayoutParams<ConstraintLayout.LayoutParams> {
        if (size != null) {
            width = size
            height = size
        }
        startToStart = if (corner.isStart) R.id.image else ConstraintLayout.LayoutParams.UNSET
        endToEnd = if (corner.isStart) ConstraintLayout.LayoutParams.UNSET else R.id.image
        topToTop = if (corner.isTop) R.id.image else ConstraintLayout.LayoutParams.UNSET
        bottomToBottom = if (corner.isTop) ConstraintLayout.LayoutParams.UNSET else R.id.image
        marginStart = if (corner.isStart) horizontalInset else 0
        marginEnd = if (corner.isStart) 0 else horizontalInset
        topMargin = if (corner.isTop) verticalInset else 0
        bottomMargin = if (corner.isTop) 0 else verticalInset
    }
}
