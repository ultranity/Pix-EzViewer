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
import com.google.android.material.motion.MotionUtils
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.CardDownloadStyle
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.ui.common.dp
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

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
    private val surface = MaterialColors.getColor(views.root, MaterialR.attr.colorSurface)
    private val onSurface = MaterialColors.getColor(views.root, MaterialR.attr.colorOnSurface)
    private val dark = if (MaterialColors.isColorLight(surface)) onSurface else surface
    private val light = if (MaterialColors.isColorLight(surface)) surface else onSurface
    private val badgeGap = 4.dp
    private var style = CardStyle()
    private var styleApplied = false
    private var downloadState: WorkDownloadState? = null

    init {
        views.content.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) updateSizes()
            placeOverlays()
        }
    }

    fun applyStyle(style: CardStyle) {
        val previous = this.style.takeIf { styleApplied }
        if (previous == style) return
        this.style = style
        styleApplied = true
        if (previous?.avatarVisible != style.avatarVisible) views.avatar.isVisible = style.avatarVisible
        if (previous?.bookmarkVisible != style.bookmarkVisible) {
            views.bookmark.isVisible = style.bookmarkVisible
            views.downloadStatus.setBackgroundResource(if (style.bookmarkVisible) 0 else R.drawable.card_badge_background)
            views.downloadCheck.updateLayoutParams<FrameLayout.LayoutParams> {
                gravity = if (style.bookmarkVisible) Gravity.BOTTOM or Gravity.END else Gravity.CENTER
            }
        }
        if (previous?.titleVisible != style.titleVisible) {
            views.title.isVisible = style.titleVisible
            views.authorName.setPadding(8.dp, if (style.titleVisible) 0 else 4.dp, 8.dp, 4.dp)
        }
        if (previous?.authorVisible != style.authorVisible) views.authorName.isVisible = style.authorVisible
        if (previous?.avatarOpacity != style.avatarOpacity) views.avatar.alpha = style.avatarOpacity / 100f
        if (previous?.bookmarkOpacity != style.bookmarkOpacity) {
            val opacity = style.bookmarkOpacity / 100f
            val iconOpacity = (style.bookmarkOpacity.toFloat() / CardStyle.DEFAULT_BOOKMARK_OPACITY).coerceAtMost(1f)
            views.bookmark.backgroundTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(dark, (255 * opacity).roundToInt()))
            views.bookmark.iconTint = ColorStateList.valueOf(ColorUtils.setAlphaComponent(light, (255 * iconOpacity).roundToInt()))
        }
        if (previous?.avatarSize != style.avatarSize ||
            previous.avatarVisible != style.avatarVisible ||
            previous.bookmarkSize != style.bookmarkSize ||
            previous.bookmarkVisible != style.bookmarkVisible
        ) {
            updateSizes()
        }
        if (previous?.bookmarkVisible != style.bookmarkVisible || previous.downloadStyle != style.downloadStyle) {
            renderDownload(animate = false)
        }
        if (previous?.avatarPosition != style.avatarPosition ||
            previous.bookmarkPosition != style.bookmarkPosition ||
            previous.avatarVisible != style.avatarVisible ||
            previous.bookmarkVisible != style.bookmarkVisible
        ) {
            placeOverlays()
        }
    }

    private fun updateSizes() {
        val width = views.content.width.takeIf { it > 0 } ?: Int.MAX_VALUE
        val avatarSize = style.avatarSize.pixels(24).coerceAtMost(width)
        val statusSize = (if (style.bookmarkVisible) style.bookmarkSize.pixels(32) else 20.dp).coerceAtMost(width)
        views.avatar.resize(avatarSize)
        views.bookmark.resize(statusSize)
        views.bookmark.iconSize = (statusSize * 0.6f).roundToInt()
        views.downloadStatus.resize(statusSize)
        views.downloadRing.indicatorSize = statusSize
        val minHeight = maxOf(if (style.avatarVisible) avatarSize else 0, statusSize) + 2 * badgeGap
        if (views.image.minimumHeight != minHeight) {
            views.image.minimumHeight = minHeight
            views.image.updateLayoutParams<ConstraintLayout.LayoutParams> { matchConstraintMinHeight = minHeight }
        }
    }

    private fun CardSize.pixels(small: Int) = (small + ordinal * 8).dp

    private fun View.resize(size: Int) {
        if (layoutParams.width == size && layoutParams.height == size) return
        updateLayoutParams {
            width = size
            height = size
        }
    }

    private fun placeOverlays() {
        val image = views.image
        if (image.width == 0 || image.height == 0) return

        val avatar = if (style.avatarVisible) style.avatarPosition.overlayRect(image.width, image.height, views.avatar.width) else null
        if (avatar != null) views.avatar.moveTo(avatar)
        val status = style.bookmarkPosition.overlayRect(image.width, image.height, views.downloadStatus.width)
        views.bookmark.moveTo(status)
        views.downloadStatus.moveTo(status)
        val visibleStatus = status.takeIf { style.bookmarkVisible || views.downloadStatus.isVisible }

        val count = views.count
        if (count.isVisible && count.width > 0 && count.height > 0) {
            val topEnd = count.imageRect()
            val badge = topEnd.avoidOverlays(image.width, image.height, badgeGap, avatar, visibleStatus)
            count.alpha = if (badge == null) 0f else 1f
            if (badge != null) count.moveTo(badge)
        }

        val check = views.selectionCheck
        if (check.isVisible && check.width > 0 && check.height > 0) {
            val center = check.imageRect()
            check.moveTo(center.avoidOverlays(image.width, image.height, badgeGap, avatar, visibleStatus) ?: center)
        }
    }

    private fun View.imageRect() = CardRect(left - views.image.left, top - views.image.top, width, height)

    private fun View.moveTo(rect: CardRect) {
        translationX = (views.image.left + rect.left - left).toFloat()
        translationY = (views.image.top + rect.top - top).toFloat()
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
        views.selectionCheck.isVisible = selected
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
        val statusWasVisible = views.downloadStatus.isVisible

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
                        .setDuration(MotionUtils.resolveThemeDuration(context, MaterialR.attr.motionDurationShort4, 200).toLong())
                        .setInterpolator(DecelerateInterpolator())
                        .start()
                }
            }
        }
        if (statusWasVisible != views.downloadStatus.isVisible) placeOverlays()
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
}
