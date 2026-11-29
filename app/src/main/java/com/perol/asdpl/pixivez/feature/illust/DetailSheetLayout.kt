package com.perol.asdpl.pixivez.feature.illust

import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentPictureXBinding
import com.perol.asdpl.pixivez.ui.common.dp
import com.google.android.material.R as MaterialR

/** Positions the same action above either the sheet's action row or the end of the artwork. */
internal class DetailSheetLayout(
    private val binding: FragmentPictureXBinding,
    private val initialState: DetailSheetState,
    private val onExpanded: (Boolean) -> Unit,
) {
    private val context = binding.root.context
    private val info = binding.infoSheet
    private val fab = binding.workActionFab
    private val margin = context.resources.getDimensionPixelSize(R.dimen.detail_control_margin)
    private val wide = context.resources.configuration.screenWidthDp >= 840
    private val showToolbar = appSettings.showPictureActionBar
    private val statusInsetForArtwork = appSettings.showPictureStatusBar
    private var topInset = 0
    private var bottomInset = 0
    private var available = false
    private var state = if (wide) DetailSheetState.Expanded else initialState
    private var requestedState: DetailSheetState? = null
    private var docked = true
    private var immersive = false
    private val fade =
        SpringAnimation(binding.topControls, DynamicAnimation.ALPHA).apply {
            spring = context.springForce(MaterialR.attr.motionSpringFastEffects)
            addEndListener { _, canceled, _, _ ->
                if (!canceled && immersive) binding.topControls.isInvisible = true
            }
        }
    private val behavior =
        if (wide) {
            null
        } else {
            BottomSheetBehavior.from(info.root).apply {
                isFitToContents = false
                isHideable = initialState == DetailSheetState.Hidden
                isGestureInsetBottomIgnored = true
                state = initialState.behaviorState
            }
        }

    init {
        if (wide) {
            val panelWidth = context.resources.getDimensionPixelSize(R.dimen.detail_panel_width)
            binding.artwork.updateLayoutParams<CoordinatorLayout.LayoutParams> { marginEnd = panelWidth }
            info.root.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                behavior = null
                width = panelWidth
                gravity = Gravity.END
            }
            info.root.setBackgroundColor(MaterialColors.getColor(info.root, MaterialR.attr.colorSurfaceContainerLow))
            info.dragHandle.isVisible = false
            info.sheetHeader.updatePadding(top = margin)
        }
        binding.topControls.isVisible = showToolbar
        binding.pageCounter.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = 8.dp }
        val statusColor = MaterialColors.getColor(binding.root, MaterialR.attr.colorSurface)
        binding.statusScrim.setBackgroundColor(ColorUtils.setAlphaComponent(statusColor, 222))
        binding.topControls.background =
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ColorUtils.setAlphaComponent(statusColor, 222), ColorUtils.setAlphaComponent(statusColor, 0)),
            )
        fab.setAnimationEnabled(context.systemAnimationsEnabled())
        behavior?.apply {
            // Keep the page and its counter accessible with the standard sheet.
            setUpdateImportantForAccessibilityOnSiblings(false)
            setAutoExpandOnRequestChildRectangleOffscreen(false)
            addBottomSheetCallback(
                object : BottomSheetBehavior.BottomSheetCallback() {
                    override fun onStateChanged(
                        bottomSheet: View,
                        newState: Int,
                    ) {
                        if (newState == BottomSheetBehavior.STATE_DRAGGING) requestedState = null
                        val settled = newState.toDetailSheetState() ?: return
                        this@DetailSheetLayout.state = settled
                        requestedState = null
                        if (settled != DetailSheetState.Hidden) isHideable = false
                        if (available) onExpanded(settled == DetailSheetState.Expanded)
                        updateFab()
                    }

                    override fun onSlide(
                        bottomSheet: View,
                        slideOffset: Float,
                    ) {
                        updateFab()
                    }
                },
            )
        }
        binding.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateGeometry() }
        // The peek follows the header: title, badges and the author row settle after the work binds.
        info.sheetHeader.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) updateGeometry()
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            if (topInset != safe.top || bottomInset != safe.bottom) {
                topInset = safe.top
                bottomInset = safe.bottom
                binding.statusScrim.updateLayoutParams<ViewGroup.LayoutParams> { height = topInset }
                binding.topControls.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = topInset }
                binding.pageCounter.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = topInset + 8.dp }
                binding.detailFabContainer.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    bottomMargin = bottomInset + margin
                }
                info.root.updatePadding(top = if (wide) topInset else 0)
                if (wide) info.infoList.updatePadding(bottom = bottomInset + margin)
                binding.blockView.updatePadding(top = topInset, bottom = bottomInset)
                binding.root.requestLayout()
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    fun setAvailable(show: Boolean) {
        if (available == show) return
        available = show
        info.root.isInvisible = !show || state == DetailSheetState.Hidden
        binding.detailFabContainer.isInvisible = !show
        if (show) {
            onExpanded(state == DetailSheetState.Expanded)
            updateGeometry()
        } else {
            setImmersive(false)
        }
    }

    fun onArtworkScroll(
        dy: Int,
        atEnd: Boolean,
    ) {
        val sheet = behavior ?: return
        if (!available || sheet.state == BottomSheetBehavior.STATE_DRAGGING) return
        val current = requestedState ?: state
        val next = detailSheetAfterArtworkScroll(current, dy, atEnd)
        if (next != current) {
            requestedState = next
            if (next == DetailSheetState.Hidden) {
                sheet.isHideable = true
            } else {
                info.root.isInvisible = false
            }
            if (!context.systemAnimationsEnabled()) {
                val targetTop = binding.root.height - if (next == DetailSheetState.Hidden) 0 else sheet.peekHeight
                ViewCompat.offsetTopAndBottom(info.root, targetTop - info.root.top)
            }
            sheet.state = next.behaviorState
        }
        if (dy != 0 || atEnd) setImmersive(dy > 0 && !atEnd)
    }

    private fun setImmersive(hide: Boolean) {
        if (immersive == hide) return
        immersive = hide
        val controls = binding.topControls
        controls.importantForAccessibility =
            if (hide) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        if (showToolbar) {
            if (context.systemAnimationsEnabled()) {
                if (!hide) controls.isVisible = true
                fade.animateToFinalPosition(if (hide) 0f else 1f)
            } else {
                controls.alpha = if (hide) 0f else 1f
                controls.isInvisible = hide
            }
        }
    }

    private fun updateGeometry() {
        if (!available || binding.root.height == 0 || info.sheetHeader.height == 0) return
        val windowHeight = binding.root.height
        behavior?.let { sheet ->
            val peek = info.sheetHeader.height + bottomInset
            sheet.peekHeight = peek
            val expandedTop =
                maxOf(
                    topInset,
                    if (showToolbar) binding.topControls.bottom else 0,
                    if (binding.pageCounter.isVisible) binding.pageCounter.bottom else 0,
                )
            if (sheet.expandedOffset != expandedTop) {
                sheet.expandedOffset = expandedTop
                binding.root.requestLayout()
            }
            val bodyPadding = bottomInset + margin + expandedTop
            if (info.infoList.paddingBottom != bodyPadding) info.infoList.updatePadding(bottom = bodyPadding)
            // Keep a distinct half stop and space for the body on short landscape screens.
            val halfHeight = maxOf(windowHeight * 0.58f, peek + 48.dp.toFloat())
            val maxHalfHeight = (windowHeight - expandedTop - 8.dp).coerceAtLeast(peek + 1)
            val ratio = (minOf(halfHeight, maxHalfHeight.toFloat()) / windowHeight).coerceAtMost(0.99f)
            if (sheet.halfExpandedRatio != ratio) {
                sheet.halfExpandedRatio = ratio
                binding.root.requestLayout()
            }
        }
        val artworkTop = if (statusInsetForArtwork) topInset else 0
        val artworkBottom = behavior?.peekHeight ?: bottomInset
        if (binding.recyclerview.paddingTop != artworkTop || binding.recyclerview.paddingBottom != artworkBottom) {
            binding.recyclerview.updatePadding(top = artworkTop, bottom = artworkBottom)
        }
        updateFab()
    }

    private fun updateFab() {
        if (!available || info.actionRow.height == 0) return
        val host = binding.detailFabContainer
        if (host.height == 0) return
        val row = info.actionRow
        val floatingTop = binding.root.height - bottomInset - margin - host.height + host.paddingBottom
        val rowTop = info.root.top + info.sheetHeader.top + row.top + (row.height - host.height) / 2
        val belowPeek = behavior?.calculateSlideOffset()?.let { (-it).coerceIn(0f, 1f) } ?: 0f
        // The body only shows once the sheet rises; at the peek it would peek out under the navigation bar.
        behavior?.let { sheet ->
            val settledLow = sheet.state == BottomSheetBehavior.STATE_COLLAPSED || sheet.state == BottomSheetBehavior.STATE_HIDDEN
            info.infoList.alpha = if (settledLow) 0f else (sheet.calculateSlideOffset() / BODY_FADE_RANGE).coerceIn(0f, 1f)
        }
        val dockedTop = rowTop - (behavior?.peekHeight ?: 0) * belowPeek
        val targetTop = dockedTop + (floatingTop - dockedTop) * belowPeek
        val shouldDock = belowPeek < 0.5f
        host.translationY = targetTop - host.top
        host.translationZ = info.root.elevation
        if (docked != shouldDock) {
            docked = shouldDock
            if (context.systemAnimationsEnabled()) {
                if (docked) fab.extend() else fab.shrink()
            } else {
                fab.isExtended = docked
            }
        }
        val progressGravity = if (docked) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER
        val progress = binding.fabDownloadProgress
        val progressMargin = if (docked) ((fab.collapsedSize - progress.measuredWidth) / 2).coerceAtLeast(0) else 0
        val progressParams = progress.layoutParams as FrameLayout.LayoutParams
        if (progressParams.gravity != progressGravity || progressParams.marginStart != progressMargin) {
            progress.updateLayoutParams<FrameLayout.LayoutParams> {
                gravity = progressGravity
                marginStart = progressMargin
            }
        }
        if (!wide) info.root.isInvisible = state == DetailSheetState.Hidden && behavior?.state == BottomSheetBehavior.STATE_HIDDEN
    }

    fun saveState(): DetailSheetState = if (wide) initialState else requestedState ?: state

    companion object {
        private const val BODY_FADE_RANGE = 0.15f

        private val DetailSheetState.behaviorState: Int
            get() =
                when (this) {
                    DetailSheetState.Hidden -> BottomSheetBehavior.STATE_HIDDEN
                    DetailSheetState.Collapsed -> BottomSheetBehavior.STATE_COLLAPSED
                    DetailSheetState.HalfExpanded -> BottomSheetBehavior.STATE_HALF_EXPANDED
                    DetailSheetState.Expanded -> BottomSheetBehavior.STATE_EXPANDED
                }

        private fun Int.toDetailSheetState(): DetailSheetState? =
            when (this) {
                BottomSheetBehavior.STATE_HIDDEN -> DetailSheetState.Hidden
                BottomSheetBehavior.STATE_COLLAPSED -> DetailSheetState.Collapsed
                BottomSheetBehavior.STATE_HALF_EXPANDED -> DetailSheetState.HalfExpanded
                BottomSheetBehavior.STATE_EXPANDED -> DetailSheetState.Expanded
                else -> null
            }
    }
}
