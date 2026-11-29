package com.perol.asdpl.pixivez.feature.illust.list

import android.content.res.ColorStateList
import android.graphics.RectF
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.View
import androidx.annotation.AttrRes
import androidx.annotation.StyleRes
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerSize
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.CardPosition
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.workBookmarkColor
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.ui.common.dp
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

internal data class CardCornerSize(
    val minimum: Float,
    val fraction: Float,
) : CornerSize {
    fun pixels(shortEdge: Float): Float {
        val maximum = shortEdge / 2f
        val start = minimum.coerceAtMost(maximum)
        return start + (maximum - start) * fraction
    }

    override fun getCornerSize(bounds: RectF) = pixels(minOf(bounds.width(), bounds.height()))
}

internal class WorkCard(
    private val views: ViewIllustCardBinding,
) {
    private val context = views.root.context
    private val primary = MaterialColors.getColor(views.root, androidx.appcompat.R.attr.colorPrimary)
    private val error = MaterialColors.getColor(views.root, androidx.appcompat.R.attr.colorError)
    private var highlight = context.workHighlightColor()
    private var bookmarkColor = context.workBookmarkColor()
    private val selectionScrim = ColorUtils.setAlphaComponent(primary, 96)
    private val selectionCheckTint = ColorStateList.valueOf(MaterialColors.getColor(views.root, MaterialR.attr.colorOnPrimary))
    private val surface = MaterialColors.getColor(views.root, MaterialR.attr.colorSurface)
    private val onSurface = MaterialColors.getColor(views.root, MaterialR.attr.colorOnSurface)
    private val dark = if (MaterialColors.isColorLight(surface)) onSurface else surface
    private val light = if (MaterialColors.isColorLight(surface)) surface else onSurface
    private val minimumCorner =
        ShapeAppearanceModel
            .builder(context, themeStyle(MaterialR.attr.shapeAppearanceCornerExtraSmall), 0)
            .build()
            .topLeftCornerSize
            .getCornerSize(RectF())
    private val avatarRippleMask = MaterialShapeDrawable()
    private val badgeBackground = MaterialShapeDrawable()
    private val badgeGap = 4.dp
    private var style = CardStyle()
    private var styleApplied = false
    private var bookmarked = false
    private var followed = false
    private var downloadState: WorkDownloadState? = null

    init {
        views.avatar.foreground =
            RippleDrawable(
                ColorStateList.valueOf(MaterialColors.getColor(views.root, androidx.appcompat.R.attr.colorControlHighlight)),
                null,
                avatarRippleMask,
            )
        views.count.background = badgeBackground
        views.content.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) updateSizes()
            placeOverlays()
        }
        views.count.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeOverlays() }
        views.image.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeOverlays() }
        views.textBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeOverlays() }
    }

    fun applyStyle(style: CardStyle) {
        val previous = this.style.takeIf { styleApplied }
        if (previous == style) return
        this.style = style
        styleApplied = true
        views.avatar.isVisible = style.avatarVisible
        views.bookmark.isVisible = style.bookmarkVisible
        views.title.isVisible = style.titleVisible
        views.authorName.isVisible = style.authorVisible
        views.textBar.isVisible = style.authorVisible || style.titleVisible
        views.avatar.alpha = style.avatarOpacity / 100f
        updateBadgeVisibility()
        updateSizes()

        if (previous?.avatarRadius != style.avatarRadius) {
            val shape = roundedShape(CardCornerSize(minimumCorner, style.avatarRadius))
            views.avatar.shapeAppearanceModel = shape
            avatarRippleMask.shapeAppearanceModel = shape
        }
        if (previous?.bookmarkRadius != style.bookmarkRadius || previous.bookmarkVisible != style.bookmarkVisible) {
            val corner = CardCornerSize(minimumCorner, style.bookmarkRadius)
            views.bookmark.shapeAppearanceModel = roundedShape(corner)
            views.downloadRing.setCornerSize(if (style.bookmarkVisible) corner else CardCornerSize(0f, 1f))
        }
        if (previous?.badgeRadius != style.badgeRadius) {
            badgeBackground.shapeAppearanceModel = roundedShape(CardCornerSize(minimumCorner, style.badgeRadius))
        }
        if (previous?.bookmarkOpacity != style.bookmarkOpacity) {
            views.bookmark.backgroundTintList = ColorStateList.valueOf(dark.withOpacity(style.bookmarkOpacity))
            tintBookmark()
        }
        if (previous?.badgeOpacity != style.badgeOpacity) {
            badgeBackground.fillColor = ColorStateList.valueOf(dark.withOpacity(style.badgeOpacity))
        }
        if (previous?.badgeSize != style.badgeSize) {
            val appearance =
                when (style.badgeSize) {
                    CardSize.SMALL -> MaterialR.attr.textAppearanceLabelSmall
                    CardSize.MEDIUM -> MaterialR.attr.textAppearanceLabelMedium
                    CardSize.LARGE -> MaterialR.attr.textAppearanceLabelLarge
                }
            TextViewCompat.setTextAppearance(views.count, themeStyle(appearance))
            val horizontal = (4 + style.badgeSize.ordinal * 2).dp
            val vertical = (2 + style.badgeSize.ordinal).dp
            views.count.setPaddingRelative(horizontal, vertical, horizontal, vertical)
        }
        if (previous?.badgeOpacity != style.badgeOpacity || previous.badgeSize != style.badgeSize) {
            val opacity = (style.badgeOpacity * 100 / CardStyle.DEFAULT_BADGE_OPACITY).coerceAtMost(100)
            views.count.setTextColor(light.withOpacity(opacity))
        }
        placeOverlays()
    }

    @StyleRes
    private fun themeStyle(
        @AttrRes attribute: Int,
    ): Int {
        val value = TypedValue()
        check(context.theme.resolveAttribute(attribute, value, true)) {
            "Missing work card style: ${context.resources.getResourceName(attribute)}"
        }
        return value.resourceId
    }

    private fun roundedShape(corner: CornerSize) = ShapeAppearanceModel.builder().setAllCornerSizes(corner).build()

    private fun Int.withOpacity(percent: Int) = ColorUtils.setAlphaComponent(this, (255 * percent / 100f).roundToInt())

    private fun updateSizes() {
        val width = views.content.width.takeIf { it > 0 } ?: Int.MAX_VALUE
        val avatarSize = style.avatarSize.pixels(24).coerceAtMost(width)
        val statusSize = (if (style.bookmarkVisible) style.bookmarkSize.pixels(32) else 20.dp).coerceAtMost(width)
        views.avatar.resize(avatarSize)
        views.bookmarkSlot.resize(statusSize)
        val iconSize = (statusSize * 0.6f).roundToInt()
        if (views.bookmark.iconSize != iconSize) views.bookmark.iconSize = iconSize
        updateDocks()
        val minHeight = maxOf(if (style.avatarVisible) avatarSize else 0, statusSize) + 2 * badgeGap
        if (views.image.minimumHeight != minHeight) {
            views.image.minimumHeight = minHeight
            views.image.updateLayoutParams<ConstraintLayout.LayoutParams> { matchConstraintMinHeight = minHeight }
        }
    }

    private fun updateDocks() {
        updateDock(views.avatarDock, views.avatar, style.avatarDocked && views.avatar.isVisible)
        updateDock(views.bookmarkDock, views.bookmarkSlot, style.bookmarkDocked && statusVisible)
    }

    private fun updateDock(
        dock: View,
        overlay: View,
        active: Boolean,
    ) {
        val visibility = if (active && views.textBar.isVisible) View.INVISIBLE else View.GONE
        if (dock.visibility != visibility) dock.visibility = visibility
        if (visibility != View.GONE) dock.resize(overlay.layoutParams.width)
    }

    private fun CardSize.pixels(small: Int) = (small + ordinal * 8).dp

    private fun View.resize(size: Int) {
        if (layoutParams.width == size && layoutParams.height == size) return
        updateLayoutParams {
            width = size
            height = size
        }
    }

    private val statusVisible get() = style.bookmarkVisible || downloadState != null

    private fun placeOverlays() {
        val image = views.image
        if (image.width == 0 || image.height == 0) return
        val rtl = views.content.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val start = if (rtl) 1f else 0f
        val end = 1f - start

        val avatar =
            if (views.avatar.isVisible) {
                positionAction(
                    views.avatar,
                    views.avatarDock,
                    style.avatarPosition,
                    CardPosition(start, 0f),
                )
            } else {
                null
            }
        val status =
            if (statusVisible) {
                positionAction(
                    views.bookmarkSlot,
                    views.bookmarkDock,
                    style.bookmarkPosition,
                    CardPosition(end, 1f),
                )
            } else {
                null
            }

        val count = views.count
        if (count.isVisible && count.width > 0 && count.height > 0) {
            val explicit = style.badgePosition
            val badge =
                if (explicit != null) {
                    explicit.overlayRect(image.width, image.height, count.width, count.height)
                } else {
                    val left = if (rtl) badgeGap else image.width - badgeGap - count.width
                    CardRect(left, badgeGap, count.width, count.height)
                        .avoidOverlays(image.width, image.height, badgeGap, avatar, status)
                }
            count.alpha = if (badge == null) 0f else 1f
            if (badge != null) count.moveTo(badge)
        }

        val check = views.selectionCheck
        if (check.isVisible && check.width > 0 && check.height > 0) {
            val center = CardPosition(0.5f, 0.5f).overlayRect(image.width, image.height, check.width, check.height)
            check.moveTo(center.avoidOverlays(image.width, image.height, badgeGap, avatar, status) ?: center)
        }
    }

    // Reserving space in the bar while keeping the same view parent lets an in-progress drag cross the image boundary.
    private fun positionAction(
        overlay: View,
        dock: View,
        position: CardPosition?,
        default: CardPosition,
    ): CardRect? {
        val image = views.image
        if (dock.visibility != View.GONE) {
            overlay.moveTo(
                CardRect(views.textBar.left + dock.left - image.left, views.textBar.top + dock.top - image.top, dock.width, dock.height),
            )
            return null
        }
        return (position ?: default).overlayRect(image.width, image.height, overlay.width, overlay.height).also { overlay.moveTo(it) }
    }

    private fun View.moveTo(rect: CardRect) {
        translationX = (views.image.left + rect.left - left).toFloat()
        translationY = (views.image.top + rect.top - top).toFloat()
    }

    fun bindBadge(label: String?) {
        views.count.text = label
        updateBadgeVisibility()
        placeOverlays()
    }

    private fun updateBadgeVisibility() {
        views.count.isVisible = style.badgeVisible && views.count.text.isNotEmpty()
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
        this.bookmarked = bookmarked
        this.followed = followed
        views.bookmark.setIconResource(if (bookmarked) R.drawable.ic_love else R.drawable.ic_love_outline)
        views.bookmark.isChecked = bookmarked
        ViewCompat.setStateDescription(
            views.bookmark,
            context.getString(if (bookmarked) R.string.bookmarked else R.string.not_bookmarked),
        )
        tintActions()
    }

    private fun tintActions() {
        tintBookmark()
        views.avatar.strokeColor = ColorStateList.valueOf(if (followed) highlight else primary)
    }

    private fun tintBookmark() {
        val color = if (bookmarked) bookmarkColor else light
        val opacity = (style.bookmarkOpacity * 100 / CardStyle.DEFAULT_BOOKMARK_OPACITY).coerceAtMost(100)
        views.bookmark.iconTint = ColorStateList.valueOf(color.withOpacity(opacity))
    }

    fun refreshColors(
        highlight: Int = context.workHighlightColor(),
        bookmark: Int = context.workBookmarkColor(),
    ) {
        this.highlight = highlight
        bookmarkColor = bookmark
        tintActions()
        renderDownload()
    }

    fun bindSelection(selected: Boolean) {
        views.selectionOverlay.isVisible = selected
        views.selectionCheck.isVisible = selected
        if (selected) {
            views.selectionOverlay.setBackgroundColor(selectionScrim)
            views.selectionCheck.imageTintList = selectionCheckTint
            placeOverlays()
        }
    }

    fun bindDownload(
        state: WorkDownloadState?,
        animate: Boolean = false,
    ) {
        if (state == downloadState) return
        val wasVisible = statusVisible
        downloadState = state
        renderDownload(animate)
        if (wasVisible != statusVisible) {
            updateDocks()
            placeOverlays()
        }
        val description =
            when (state) {
                WorkDownloadState.Done -> context.getString(R.string.downloaded)
                is WorkDownloadState.Partial -> context.getString(R.string.download_partial, state.downloaded, state.pages)
                WorkDownloadState.Queued -> context.getString(R.string.card_download_queued)
                WorkDownloadState.Failed -> context.getString(R.string.card_download_failed)
                is WorkDownloadState.Running -> context.getString(R.string.card_download_running, (state.progress * 100).roundToInt())
                null -> null
            }
        ViewCompat.setStateDescription(views.root, description)
    }

    private fun renderDownload(animate: Boolean = false) {
        val color =
            when (downloadState) {
                WorkDownloadState.Done, is WorkDownloadState.Partial -> highlight
                WorkDownloadState.Failed -> error
                else -> primary
            }
        views.downloadRing.render(downloadState, color, animate)
    }
}
