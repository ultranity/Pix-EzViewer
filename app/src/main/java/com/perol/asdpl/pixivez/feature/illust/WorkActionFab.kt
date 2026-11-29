package com.perol.asdpl.pixivez.feature.illust

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.Context
import android.content.res.ColorStateList
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.AccessibilityActionCompat.ACTION_LONG_CLICK
import androidx.core.view.children
import androidx.core.view.updateLayoutParams
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.DynamicAnimation.ViewProperty
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.motion.MotionUtils
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.databinding.ViewWorkActionMenuBinding
import com.perol.asdpl.pixivez.databinding.ViewWorkActionMenuButtonBinding
import com.perol.asdpl.pixivez.ui.common.dp
import com.google.android.material.R as MaterialR

internal const val WORK_ACTION_TRANSITION = "work_action_fab"

internal fun detailFabAction(
    quickActionEnabled: Boolean,
    tapAction: WorkAction,
): WorkAction = if (quickActionEnabled && tapAction == WorkAction.Download) WorkAction.Download else WorkAction.Bookmark

internal val WorkAction.actionLabel: Int
    get() =
        when (this) {
            WorkAction.Open -> R.string.work_open_details
            WorkAction.Bookmark -> R.string.work_bookmark
            WorkAction.Download -> R.string.download
            WorkAction.BookmarkDownloadFollow -> R.string.work_bookmark_download_follow
            WorkAction.Select -> R.string.multi_select
            WorkAction.Details -> R.string.work_action_dialog
        }

/** The action's label, with a smaller second line for an action whose name does not say everything it does. */
internal fun Context.workActionText(action: WorkAction): CharSequence {
    val label = getString(action.actionLabel)
    if (action != WorkAction.BookmarkDownloadFollow) return label
    return SpannableStringBuilder(label).append('\n').apply {
        val start = length
        append(getString(R.string.work_bookmark_download_follow_description))
        setSpan(RelativeSizeSpan(0.8f), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }
}

internal fun WorkAction.icon(bookmarked: Boolean = false): Int =
    when (this) {
        WorkAction.Open -> R.drawable.ic_gallery
        WorkAction.Bookmark -> if (bookmarked) R.drawable.ic_love else R.drawable.ic_love_outline
        WorkAction.Download -> R.drawable.ic_action_download
        WorkAction.BookmarkDownloadFollow -> R.drawable.ic_bookmark_download_follow
        WorkAction.Select -> R.drawable.ic_done_black
        WorkAction.Details -> R.drawable.ic_action_tag
    }

internal class ActionFeedback(
    private val view: View,
) {
    private var animation: ObjectAnimator? = null

    fun play() {
        reset()
        animation =
            ObjectAnimator
                .ofPropertyValuesHolder(
                    view,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.14f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.14f, 1f),
                    PropertyValuesHolder.ofFloat(View.ALPHA, 0.7f, 1f),
                ).apply {
                    duration = 240
                    interpolator = FastOutSlowInInterpolator()
                    start()
                }
    }

    fun reset() {
        animation?.cancel()
        animation = null
        view.scaleX = 1f
        view.scaleY = 1f
        view.alpha = 1f
    }
}

internal class WorkActionFab(
    private val view: FloatingActionButton,
) {
    private val feedback = ActionFeedback(view)
    private val iconTint = ColorStateList.valueOf(MaterialColors.getColor(view, MaterialR.attr.colorOnPrimaryContainer))
    private var currentIcon = 0

    fun render(
        action: WorkAction,
        bookmarked: Boolean = false,
        icon: Int = action.icon(bookmarked),
        bookmarkedTint: Int? = null,
        downloaded: Boolean = false,
        highlightTint: Int? = null,
    ) {
        view.supportImageTintList =
            if (action == WorkAction.Bookmark && bookmarked) {
                bookmarkedTint?.let(ColorStateList::valueOf)
            } else if (action == WorkAction.Download && downloaded) {
                highlightTint?.let(ColorStateList::valueOf)
            } else {
                iconTint
            }
        if (icon == currentIcon) return
        if (currentIcon != 0 && view.isShown) feedback.play()
        currentIcon = icon
        view.setImageResource(icon)
    }
}

internal class ListWorkActionFab(
    private val view: ExtendedFloatingActionButton,
) {
    private var currentAction: WorkAction? = null

    fun render(action: WorkAction) {
        if (action == currentAction) return
        val extended = action != WorkAction.Open
        val container = if (extended) MaterialR.attr.colorTertiaryContainer else MaterialR.attr.colorPrimaryContainer
        val onContainer = if (extended) MaterialR.attr.colorOnTertiaryContainer else MaterialR.attr.colorOnPrimaryContainer
        val foreground = MaterialColors.getColor(view, onContainer)
        view.backgroundTintList = ColorStateList.valueOf(MaterialColors.getColor(view, container))
        view.setTextColor(foreground)
        view.iconTint = ColorStateList.valueOf(foreground)
        view.setIconResource(action.icon())
        if (extended || currentAction == null) view.setText(action.actionLabel)
        when {
            currentAction == null || !view.context.systemAnimationsEnabled() -> view.isExtended = extended
            extended -> view.extend()
            else -> view.shrink()
        }
        currentAction = action
    }
}

internal class WorkActionFabMenu(
    private val fab: View,
    private val parent: ViewGroup,
    private val actions: List<WorkAction>,
    private val lifecycleOwner: LifecycleOwner,
    private val backPressedDispatcher: OnBackPressedDispatcher,
    private val onPrivateBookmark: (() -> Unit)? = null,
    private val onActionSelected: (WorkAction) -> Unit,
) {
    private var overlay: ViewWorkActionMenuBinding? = null
    private var bookmarkButton: MaterialButton? = null
    private var backCallback: OnBackPressedCallback? = null
    private var dismissing = false
    private val runningAnimations = mutableMapOf<Pair<View, ViewProperty>, SpringAnimation>()
    private var stopWatchingVisibility: (() -> Unit)? = null

    fun toggle(
        selectedAction: WorkAction? = null,
        bookmarked: Boolean = false,
    ) {
        if (overlay == null) {
            show(selectedAction, bookmarked)
        } else {
            dismiss()
        }
    }

    fun renderBookmark(bookmarked: Boolean) {
        val button = bookmarkButton ?: return
        button.setText(if (bookmarked) R.string.dislike else WorkAction.Bookmark.actionLabel)
        button.setIconResource(WorkAction.Bookmark.icon(bookmarked))
        button.iconTint =
            if (bookmarked) null else ColorStateList.valueOf(MaterialColors.getColor(button, MaterialR.attr.colorOnSecondaryContainer))
    }

    fun dismiss() {
        val menuOverlay = overlay ?: return
        if (dismissing) return
        if (!parent.context.systemAnimationsEnabled()) {
            removeOverlay(menuOverlay)
            return
        }
        dismissing = true
        val motions =
            menuOverlay.actionList.children
                .flatMap { button ->
                    sequenceOf(
                        button.animateSpring(DynamicAnimation.TRANSLATION_Y, 24.dp.toFloat(), MaterialR.attr.motionSpringFastSpatial),
                        button.animateSpring(DynamicAnimation.ALPHA, 0f, MaterialR.attr.motionSpringFastEffects),
                    )
                }.toMutableList()
        motions += menuOverlay.scrim.animateSpring(DynamicAnimation.ALPHA, 0f, MaterialR.attr.motionSpringFastEffects)
        var endedMotions = 0
        motions.forEach { animation ->
            animation.addEndListener { _, canceled, _, _ ->
                if (!canceled && ++endedMotions == motions.size) removeOverlay(menuOverlay)
            }
            animation.start()
        }
    }

    private fun show(
        selectedAction: WorkAction?,
        bookmarked: Boolean,
    ) {
        val inflater = LayoutInflater.from(parent.context)
        val menuOverlay = ViewWorkActionMenuBinding.inflate(inflater, parent, false)
        menuOverlay.scrim.setOnClickListener { dismiss() }

        actions.forEach { action ->
            val button = ViewWorkActionMenuButtonBinding.inflate(inflater, menuOverlay.actionList, true).root
            button.text = parent.context.workActionText(action)
            button.setIconResource(action.icon())
            button.isCheckable = selectedAction != null
            button.isChecked = action == selectedAction
            if (action == WorkAction.Bookmark && onPrivateBookmark != null) {
                bookmarkButton = button
                renderBookmark(bookmarked)
                button.setOnLongClickListener {
                    if (!dismissing) {
                        dismiss()
                        onPrivateBookmark.invoke()
                    }
                    true
                }
                ViewCompat.replaceAccessibilityAction(
                    button,
                    ACTION_LONG_CLICK,
                    parent.context.getString(R.string.bookmark_private),
                ) { _, _ -> button.performLongClick() }
            }
            button.setOnClickListener {
                if (!dismissing) {
                    dismiss()
                    onActionSelected(action)
                }
            }
        }
        val fabLocation = IntArray(2)
        val parentLocation = IntArray(2)
        fab.getLocationOnScreen(fabLocation)
        parent.getLocationOnScreen(parentLocation)
        val fabLeft = fabLocation[0] - parentLocation[0]
        val fabTop = fabLocation[1] - parentLocation[1]
        menuOverlay.actionScroll.updateLayoutParams<FrameLayout.LayoutParams> {
            marginEnd = if (parent.layoutDirection == View.LAYOUT_DIRECTION_RTL) fabLeft else parent.width - fabLeft - fab.width
            bottomMargin = parent.height - fabTop + 8.dp
        }
        parent.addView(menuOverlay.root)
        overlay = menuOverlay
        val observer = parent.viewTreeObserver
        val visibilityListener =
            ViewTreeObserver.OnPreDrawListener {
                if (fab.isShown) {
                    fab.getLocationOnScreen(fabLocation)
                    parent.getLocationOnScreen(parentLocation)
                    menuOverlay.actionScroll.translationY = (fabLocation[1] - parentLocation[1] - fabTop).toFloat()
                } else {
                    removeOverlay(menuOverlay)
                }
                true
            }
        observer.addOnPreDrawListener(visibilityListener)
        stopWatchingVisibility = {
            if (observer.isAlive) observer.removeOnPreDrawListener(visibilityListener)
        }

        val callback =
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    dismiss()
                }
            }
        backCallback = callback
        backPressedDispatcher.addCallback(lifecycleOwner, callback)

        if (parent.context.systemAnimationsEnabled()) {
            menuOverlay.scrim.animateSpring(DynamicAnimation.ALPHA, 1f, MaterialR.attr.motionSpringFastEffects).start()
            menuOverlay.actionList.children.forEach { button ->
                button.alpha = 0f
                button.translationY = 24.dp.toFloat()
                button.animateSpring(DynamicAnimation.TRANSLATION_Y, 0f, MaterialR.attr.motionSpringFastSpatial).start()
                button.animateSpring(DynamicAnimation.ALPHA, 1f, MaterialR.attr.motionSpringFastEffects).start()
            }
        } else {
            menuOverlay.scrim.alpha = 1f
        }
    }

    private fun removeOverlay(menuOverlay: ViewWorkActionMenuBinding) {
        if (overlay !== menuOverlay) return
        parent.removeView(menuOverlay.root)
        overlay = null
        bookmarkButton = null
        dismissing = false
        stopWatchingVisibility?.invoke()
        stopWatchingVisibility = null
        runningAnimations.values.toList().forEach { it.cancel() }
        backCallback?.remove()
        backCallback = null
    }

    private fun View.animateSpring(
        property: ViewProperty,
        finalValue: Float,
        springAttribute: Int,
    ): SpringAnimation {
        val key = this to property
        runningAnimations.remove(key)?.cancel()
        return SpringAnimation(this, property).apply {
            spring = context.springForce(springAttribute).apply { this.finalPosition = finalValue }
            addEndListener { animation, _, _, _ ->
                if (runningAnimations[key] === animation) runningAnimations.remove(key)
            }
            runningAnimations[key] = this
        }
    }
}

internal fun Context.springForce(motionToken: Int): SpringForce = MotionUtils.resolveThemeSpringForce(this, motionToken, 0)
