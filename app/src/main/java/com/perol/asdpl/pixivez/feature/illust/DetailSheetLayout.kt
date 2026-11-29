package com.perol.asdpl.pixivez.feature.illust

import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentPictureXBinding
import com.perol.asdpl.pixivez.ui.common.dp
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

/**
 * Lays out the artwork, the info sheet and the primary action. The sheet shows its smart peek when the artwork fits
 * above it; otherwise it keeps to its header until the user opens it or reaches the end ([DetailSheetScrollRule]).
 */
internal class DetailSheetLayout(
    private val binding: FragmentPictureXBinding,
    private val initialState: DetailSheetState,
    private val onExpanded: (Boolean) -> Unit,
) {
    private val context = binding.root.context
    private val info = binding.infoSheet
    private val margin = context.resources.getDimensionPixelSize(R.dimen.detail_control_margin)
    private val wide = context.resources.configuration.screenWidthDp >= 840
    private val showToolbar = appSettings.showPictureActionBar
    private val statusInsetForArtwork = appSettings.showPictureStatusBar
    private var topInset = 0
    private var bottomInset = 0
    private var available = false
    private var state = if (wide) DetailSheetState.Expanded else initialState
    private var requestedState: DetailSheetState? = null
    private var work: Illust? = null
    private var pages: PicturePageAdapter? = null
    private var imageFirst = true
    private var geometryApplied = false
    private var measuredWidth = 0
    private var measuredPages = arrayOfNulls<Int>(0)
    private val gestures = ViewConfiguration.get(context)
    private val scrollRule = DetailSheetScrollRule(gestures.scaledTouchSlop * 6)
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
                isHideable = false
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
            info.sheetRows.updatePadding(top = margin)
        }
        binding.detailBack.isVisible = showToolbar
        val controlsColor =
            ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(MaterialColors.getColor(binding.root, MaterialR.attr.colorSurfaceContainerHigh), 184),
            )
        binding.detailBack.backgroundTintList = controlsColor
        binding.pageCounter.chipBackgroundColor = controlsColor
        val statusColor = MaterialColors.getColor(binding.root, MaterialR.attr.colorSurface)
        binding.statusScrim.background =
            GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(ColorUtils.setAlphaComponent(statusColor, 222), ColorUtils.setAlphaComponent(statusColor, 184)),
            )
        val fabSize = context.resources.getDimensionPixelSize(MaterialR.dimen.design_fab_size_normal)
        info.primaryActionSlot.updateLayoutParams<ViewGroup.LayoutParams> {
            width = fabSize
            height = fabSize
        }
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
                        if (newState == BottomSheetBehavior.STATE_DRAGGING) {
                            requestedState = null
                            scrollRule.reset()
                        }
                        // The user moves the sheet (drag, fling or handle tap): artwork momentum must not undo it.
                        if (newState == BottomSheetBehavior.STATE_DRAGGING ||
                            (newState == BottomSheetBehavior.STATE_SETTLING && requestedState == null)
                        ) {
                            binding.recyclerview.stopScroll()
                        }
                        val settled = newState.toDetailSheetState() ?: return
                        this@DetailSheetLayout.state = settled
                        requestedState = null
                        scrollRule.onSettled(settled)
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
            // A tap on the collapsed sheet outside its buttons opens it, like its drag handle.
            info.root.setOnClickListener {
                if ((requestedState ?: this@DetailSheetLayout.state) == DetailSheetState.Collapsed) {
                    binding.recyclerview.stopScroll()
                    settle(this, DetailSheetState.HalfExpanded)
                }
            }
        }
        binding.recyclerview.addOnItemTouchListener(ArtworkSwipeWatcher())
        // Size changes requested inside a layout pass are dropped (the shared-element enter lays the page out at the
        // card's bounds first), so recompute once the pass has finished.
        binding.root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> scheduleGeometry() }
        // The peek follows the header: title, badges and the author row settle after the work binds.
        info.sheetHeader.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            if (bottom - top != oldBottom - oldTop) scheduleGeometry()
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            if (topInset != safe.top || bottomInset != safe.bottom) {
                topInset = safe.top
                bottomInset = safe.bottom
                binding.statusScrim.updateLayoutParams<ViewGroup.LayoutParams> { height = topInset }
                binding.topControls.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = topInset }
                binding.detailFabContainer.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    bottomMargin = bottomInset + margin
                }
                info.root.updatePadding(top = if (wide) topInset else 0)
                if (wide) info.infoList.updatePadding(bottom = bottomInset + margin)
                binding.blockView.updatePadding(top = topInset, bottom = bottomInset)
                binding.root.requestLayout()
            }
            val controlPadding = 12.dp
            if (binding.topControls.paddingLeft != safe.left + controlPadding ||
                binding.topControls.paddingRight != safe.right + controlPadding
            ) {
                binding.topControls.updatePadding(left = safe.left + controlPadding, right = safe.right + controlPadding)
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    fun setArtwork(
        work: Illust,
        pages: PicturePageAdapter,
    ) {
        this.work = work
        this.pages = pages
    }

    fun expand() {
        val sheet = behavior ?: return
        if (sheet.state == BottomSheetBehavior.STATE_EXPANDED) return
        binding.recyclerview.stopScroll()
        settle(sheet, DetailSheetState.Expanded)
    }

    private fun settle(
        sheet: BottomSheetBehavior<*>,
        target: DetailSheetState,
    ) {
        requestedState = target
        if (target == DetailSheetState.Hidden) sheet.isHideable = true else info.root.isInvisible = false
        if (!context.systemAnimationsEnabled()) {
            // Already at the target, the behavior settles without sliding.
            val height = binding.root.height
            val targetTop =
                when (target) {
                    DetailSheetState.Hidden -> height
                    DetailSheetState.Collapsed -> height - sheet.peekHeight
                    DetailSheetState.HalfExpanded -> (height * (1 - sheet.halfExpandedRatio)).toInt()
                    DetailSheetState.Expanded -> sheet.expandedOffset
                }
            ViewCompat.offsetTopAndBottom(info.root, targetTop - info.root.top)
        }
        sheet.state = target.behaviorState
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
        if (!available) return
        if (dy != 0 || atEnd) setImmersive(dy > 0 && !atEnd)
        if (measurePages()) scheduleGeometry()
        val sheet = behavior ?: return
        if (sheet.state == BottomSheetBehavior.STATE_DRAGGING ||
            (sheet.state == BottomSheetBehavior.STATE_SETTLING && requestedState == null)
        ) {
            return
        }
        val current = requestedState ?: state
        val next = scrollRule.next(current, imageFirst, dy, atEnd)
        if (next != current) settle(sheet, next)
    }

    /** Watches touches on the artwork, without taking them, for vertical swipes the list could not scroll. */
    private inner class ArtworkSwipeWatcher : RecyclerView.SimpleOnItemTouchListener() {
        private var downX = 0f
        private var downY = 0f
        private var couldScrollUp = false
        private var couldScrollDown = false
        private var velocity: VelocityTracker? = null

        override fun onInterceptTouchEvent(
            rv: RecyclerView,
            e: MotionEvent,
        ): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.x
                    downY = e.y
                    couldScrollUp = rv.canScrollVertically(-1)
                    couldScrollDown = rv.canScrollVertically(1)
                    velocity?.recycle()
                    velocity = VelocityTracker.obtain().apply { addMovement(e) }
                }
                MotionEvent.ACTION_MOVE -> velocity?.addMovement(e)
                MotionEvent.ACTION_UP -> {
                    val tracker = velocity ?: return false
                    tracker.addMovement(e)
                    tracker.computeCurrentVelocity(1000)
                    val swipe =
                        artworkSwipe(
                            dx = e.x - downX,
                            dy = e.y - downY,
                            velocityY = tracker.yVelocity,
                            touchSlop = gestures.scaledTouchSlop,
                            distance = gestures.scaledTouchSlop * 6,
                            minimumFlingVelocity = gestures.scaledMinimumFlingVelocity,
                            couldScrollUp = couldScrollUp,
                            couldScrollDown = couldScrollDown,
                        )
                    release()
                    if (swipe != null) onArtworkSwipe(swipe)
                }
                MotionEvent.ACTION_CANCEL -> release()
            }
            return false
        }

        private fun release() {
            velocity?.recycle()
            velocity = null
        }
    }

    private fun onArtworkSwipe(swipe: ArtworkSwipe) {
        val sheet = behavior ?: return
        if (!available || sheet.state == BottomSheetBehavior.STATE_DRAGGING) return
        if (sheet.state == BottomSheetBehavior.STATE_SETTLING && requestedState == null) return
        val current = requestedState ?: state
        val next = detailSheetAfterArtworkSwipe(current, imageFirst, swipe)
        if (next != current) settle(sheet, next)
    }

    private fun setImmersive(hide: Boolean) {
        if (immersive == hide) return
        immersive = hide
        val controls = binding.topControls
        controls.importantForAccessibility =
            if (hide) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        binding.detailBack.isClickable = !hide
        if (context.systemAnimationsEnabled()) {
            if (!hide) controls.isVisible = true
            fade.animateToFinalPosition(if (hide) 0f else 1f)
        } else {
            controls.alpha = if (hide) 0f else 1f
            controls.isInvisible = hide
        }
    }

    /** Remembers the laid-out height of every page seen so far; returns whether one changed. */
    private fun measurePages(): Boolean {
        val list = binding.recyclerview
        val layout = list.layoutManager ?: return false
        val count = pages?.itemCount ?: return false
        if (measuredPages.size != count || measuredWidth != list.width) {
            measuredPages = arrayOfNulls(count)
            measuredWidth = list.width
        }
        var changed = false
        for (child in list.children) {
            val position = list.getChildAdapterPosition(child)
            // A page whose image has not loaded yet has no height.
            if (position == RecyclerView.NO_POSITION || position >= count || child.height == 0) continue
            val height = layout.getDecoratedMeasuredHeight(child)
            if (measuredPages[position] != height) {
                measuredPages[position] = height
                changed = true
            }
        }
        return changed
    }

    private val geometryUpdate = Runnable { updateGeometry() }

    private fun scheduleGeometry() {
        binding.root.removeCallbacks(geometryUpdate)
        binding.root.post(geometryUpdate)
    }

    private fun updateGeometry() {
        val work = work ?: return
        val artwork = binding.recyclerview
        val windowHeight = binding.root.height
        val artworkWidth = binding.artwork.width
        if (!available || windowHeight == 0 || artworkWidth == 0 || info.sheetHeader.height == 0) return
        val artworkTop = if (statusInsetForArtwork) topInset else 0
        val minimumPeek = info.sheetHeader.height + bottomInset
        val dimensionsKnown = work.width > 0 && work.height > 0
        val firstScreen =
            if (!dimensionsKnown) {
                null
            } else if (wide) {
                DetailFirstScreen(
                    artworkWidth,
                    (artworkWidth.toDouble() * work.height / work.width).roundToInt(),
                    bottomInset,
                    verticalOffset = 0,
                    imageFirst = false,
                    endPeek = bottomInset,
                )
            } else {
                measurePages()
                detailFirstScreen(
                    windowHeight,
                    artworkWidth,
                    artworkTop,
                    minimumPeek,
                    minimumBody = 48.dp,
                    work.width,
                    work.height,
                    otherPageHeights = measuredPages.drop(1),
                )
            }
        val wasImageFirst = imageFirst
        imageFirst = firstScreen?.imageFirst ?: true
        if (firstScreen != null) pages?.sizeFirstPage(firstScreen, artwork.findViewHolderForAdapterPosition(0))
        val peek = firstScreen?.peek ?: minimumPeek
        var shownHeight = peek
        behavior?.let { sheet ->
            if (sheet.peekHeight != peek) {
                // Pages that turn out to fit once loaded raise the sheet from its header to the smart peek.
                sheet.setPeekHeight(peek, geometryApplied && wasImageFirst != imageFirst && context.systemAnimationsEnabled())
            }
            val expandedTop = maxOf(topInset, if (showToolbar || binding.pageCounter.isVisible) binding.topControls.bottom else 0)
            if (sheet.expandedOffset != expandedTop) {
                sheet.expandedOffset = expandedTop
                binding.root.requestLayout()
            }
            val bodyPadding = bottomInset + margin + expandedTop
            if (info.infoList.paddingBottom != bodyPadding) info.infoList.updatePadding(bottom = bodyPadding)
            // Image-first artwork opens to the height it leaves below the last picture; otherwise keep a distinct
            // half stop and space for the body on short landscape screens.
            val halfHeight =
                firstScreen?.endPeek?.takeIf { imageFirst }?.toFloat() ?: maxOf(windowHeight * 0.58f, peek + 48.dp.toFloat())
            val maxHalfHeight = (windowHeight - expandedTop - 8.dp).coerceAtLeast(peek + 1)
            val ratio = (minOf(halfHeight, maxHalfHeight.toFloat()) / windowHeight).coerceAtMost(0.99f)
            // Same rounding as the behavior's half-expanded offset.
            if (imageFirst) shownHeight = windowHeight - (windowHeight * (1 - ratio)).toInt()
            if (sheet.halfExpandedRatio != ratio) {
                sheet.halfExpandedRatio = ratio
                binding.root.requestLayout()
            }
        }
        val paddedArtworkTop = artworkTop + (firstScreen?.verticalOffset ?: 0)
        // The end of image-first artwork rests above the opened sheet, so opening there covers none of it.
        val artworkBottom = if (wide) bottomInset else shownHeight
        if (artwork.paddingTop != paddedArtworkTop || artwork.paddingBottom != artworkBottom) {
            artwork.updatePadding(top = paddedArtworkTop, bottom = artworkBottom)
        }
        scrollRule.rearmDistance = (artwork.height - paddedArtworkTop - artworkBottom).coerceAtLeast(1)
        // Artwork that now fits (a resized window) cannot scroll the hidden sheet back.
        behavior?.let { sheet ->
            if (!imageFirst && (requestedState ?: state) == DetailSheetState.Hidden) settle(sheet, DetailSheetState.Collapsed)
        }
        geometryApplied = true
        updateFab()
    }

    private fun updateFab() {
        if (!available || info.actionRow.height == 0) return
        val host = binding.detailFabContainer
        if (host.height == 0) return
        val row = info.actionRow
        val floatingTop = binding.root.height - bottomInset - margin - host.height + host.paddingBottom
        val rowTop = info.root.top + info.sheetHeader.top + info.sheetRows.top + row.top + (row.height - host.height) / 2
        val belowPeek = behavior?.calculateSlideOffset()?.let { (-it).coerceIn(0f, 1f) } ?: 0f
        val bodySpace = binding.root.height - bottomInset - info.root.top - info.infoList.top
        val body = info.infoList
        val visibleHeight = bodySpace.coerceIn(0, body.height)
        body.clipBounds = if (visibleHeight < body.height) Rect(0, 0, body.width, visibleHeight) else null
        body.importantForAccessibility =
            if (visibleHeight == 0) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        val dockedTop = rowTop - (behavior?.peekHeight ?: 0) * belowPeek
        val targetTop = dockedTop + (floatingTop - dockedTop) * belowPeek
        host.translationY = targetTop - host.top
        host.translationZ = info.root.elevation
        if (!wide) info.root.isInvisible = state == DetailSheetState.Hidden && behavior?.state == BottomSheetBehavior.STATE_HIDDEN
    }

    /**
     * The view app-wide Snackbars sit above: the collapsed sheet's top edge, or the floating button once the sheet is
     * hidden. An open sheet or the side panel leaves the Snackbar at the bottom of the page.
     */
    fun snackbarAnchor(): View? =
        when {
            wide || !available -> null
            state == DetailSheetState.Collapsed -> info.root
            state == DetailSheetState.Hidden -> binding.detailFabContainer
            else -> null
        }

    /** Hiding follows the artwork's scroll position, so a restored page starts from the collapsed header instead. */
    fun saveState(): DetailSheetState =
        when {
            wide -> initialState
            else -> (requestedState ?: state).takeUnless { it == DetailSheetState.Hidden } ?: DetailSheetState.Collapsed
        }

    companion object {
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
