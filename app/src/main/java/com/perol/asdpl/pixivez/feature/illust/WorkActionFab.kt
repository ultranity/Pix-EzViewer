package com.perol.asdpl.pixivez.feature.illust

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.content.res.ColorStateList
import android.view.View
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.WorkAction

internal const val WORK_ACTION_TRANSITION = "work_action_fab"

internal fun detailFabAction(
    quickActionEnabled: Boolean,
    tapAction: WorkAction,
): WorkAction = if (quickActionEnabled && tapAction == WorkAction.Download) WorkAction.Download else WorkAction.Bookmark

internal val WorkAction.actionLabel: Int
    get() =
        when (this) {
            WorkAction.Open -> R.string.work_open_details
            WorkAction.Bookmark -> R.string.bookmark
            WorkAction.Download -> R.string.download
            WorkAction.Select -> R.string.multi_select
            WorkAction.Details -> R.string.work_action_dialog
        }

internal fun WorkAction.icon(bookmarked: Boolean = false): Int =
    when (this) {
        WorkAction.Open -> R.drawable.ic_gallery
        WorkAction.Bookmark -> if (bookmarked) R.drawable.ic_love else R.drawable.ic_love_outline
        WorkAction.Download -> R.drawable.ic_action_download
        WorkAction.Select -> R.drawable.ic_done_black
        WorkAction.Details -> R.drawable.ic_action_tag
    }

internal fun View.workActionIconTint(): ColorStateList =
    ColorStateList.valueOf(MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnSurface))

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
    private val iconTint = view.workActionIconTint()
    private var icon = 0

    fun render(
        action: WorkAction,
        bookmarked: Boolean = false,
    ) {
        val nextIcon = action.icon(bookmarked)
        if (nextIcon == icon) return
        if (icon != 0 && view.isShown) feedback.play()
        icon = nextIcon
        view.supportImageTintList = if (action == WorkAction.Bookmark && bookmarked) null else iconTint
        view.setImageResource(nextIcon)
    }
}
