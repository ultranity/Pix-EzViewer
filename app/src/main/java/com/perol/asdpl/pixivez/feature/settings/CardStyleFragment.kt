package com.perol.asdpl.pixivez.feature.settings

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.graphics.Paint
import android.graphics.Rect
import android.os.Bundle
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.LinearLayout
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.fragment.app.Fragment
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.slider.Slider
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.CardPosition
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.CardStylePreset
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentCardStyleBinding
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.illust.list.CardDock
import com.perol.asdpl.pixivez.feature.illust.list.CardDockTarget
import com.perol.asdpl.pixivez.feature.illust.list.WorkCard
import com.perol.asdpl.pixivez.feature.illust.list.cardPositionOf
import com.perol.asdpl.pixivez.feature.illust.list.snapCenter
import com.perol.asdpl.pixivez.feature.illust.springForce
import com.perol.asdpl.pixivez.ui.common.dp
import java.text.NumberFormat
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

class CardStyleFragment : Fragment(R.layout.fragment_card_style) {
    private var _binding: FragmentCardStyleBinding? = null
    private val binding get() = _binding!!
    private var previewCard: WorkCard? = null
    private var rendering = false
    private var panelAnimation: SpringAnimation? = null
    private var selectionOutlineListener: ViewTreeObserver.OnPreDrawListener? = null

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCardStyleBinding.bind(view)
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            binding.root.orientation = LinearLayout.HORIZONTAL
            binding.controlsScroll.updateLayoutParams<LinearLayout.LayoutParams> {
                width = 0
                height = LinearLayout.LayoutParams.MATCH_PARENT
            }
        }
        binding.controls.isSaveFromParentEnabled = false
        binding.previewPanel.isSaveFromParentEnabled = false
        binding.elements.check(savedInstanceState?.getInt(SELECTED_ELEMENT, R.id.edit_avatar) ?: R.id.edit_avatar)
        setupPreview()
        setupControls()
        binding.elements.doOnLayout { revealSelectedElement() }
        render(appSettings.cardStyle.value)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _binding?.let { outState.putInt(SELECTED_ELEMENT, it.elements.checkedButtonId) }
    }

    override fun onDestroyView() {
        panelAnimation?.cancel()
        panelAnimation = null
        selectionOutlineListener?.let(binding.previewCard.content.viewTreeObserver::removeOnPreDrawListener)
        selectionOutlineListener = null
        previewCard = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupPreview() {
        val preview = binding.previewCard
        previewCard = preview.createWorkCardPreview()
        bindDrag(preview.avatar, Overlay.AVATAR, R.id.edit_avatar, R.string.card_style_avatar)
        bindDrag(preview.bookmarkSlot, Overlay.BOOKMARK, R.id.edit_bookmark, R.string.card_style_bookmark)
        bindDrag(preview.count, Overlay.BADGE, R.id.edit_badge, R.string.card_style_badge)
        preview.textBar.setOnClickListener { binding.elements.check(R.id.edit_text) }
        preview.textBar.isFocusable = true

        val context = preview.root.context
        val shapeStyle = TypedValue()
        check(context.theme.resolveAttribute(MaterialR.attr.shapeAppearanceCornerExtraSmall, shapeStyle, true)) {
            "Missing shapeAppearanceCornerExtraSmall in the card editor theme"
        }
        val shape = ShapeAppearanceModel.builder(context, shapeStyle.resourceId, 0).build()
        val outline =
            MaterialShapeDrawable(shape).apply {
                alpha = 0
                setPaintStyle(Paint.Style.STROKE)
                setStroke(2.dp.toFloat(), MaterialColors.getColor(preview.root, androidx.appcompat.R.attr.colorPrimary))
            }
        preview.content.overlay.add(outline)
        val origin = IntArray(2)
        val location = IntArray(2)
        val bounds = Rect()
        selectionOutlineListener =
            ViewTreeObserver
                .OnPreDrawListener {
                    val selected =
                        when (binding.elements.checkedButtonId) {
                            R.id.edit_avatar -> preview.avatar
                            R.id.edit_bookmark -> preview.bookmarkSlot.takeIf { preview.bookmark.isVisible }
                            R.id.edit_badge -> preview.count
                            else -> preview.textBar
                        }
                    if (selected?.isShown == true && selected.alpha > 0f) {
                        preview.content.getLocationInWindow(origin)
                        selected.getLocationInWindow(location)
                        val left = location[0] - origin[0]
                        val top = location[1] - origin[1]
                        bounds.set(left, top, left + selected.width, top + selected.height)
                    } else {
                        bounds.setEmpty()
                    }
                    if (outline.bounds != bounds) {
                        outline.bounds = bounds
                        outline.alpha = if (bounds.isEmpty) 0 else 255
                        outline.invalidateSelf()
                    }
                    true
                }.also(preview.content.viewTreeObserver::addOnPreDrawListener)
    }

    private fun setupControls() =
        with(binding) {
            presetDefault.setOnClickListener { applyStyle(CardStylePreset.DEFAULT.style) }
            presetMinimal.setOnClickListener { applyStyle(CardStylePreset.MINIMAL.style) }
            presetInfo.setOnClickListener { applyStyle(CardStylePreset.INFO_BAR.style) }
            elements.addOnButtonCheckedListener { _, _, checked ->
                if (checked) {
                    renderControls(appSettings.cardStyle.value)
                    revealSelectedElement()
                    animatePanel()
                }
            }
            overlayVisible.setOnCheckedChangeListener { _, checked ->
                updateStyle {
                    when (elements.checkedButtonId) {
                        R.id.edit_avatar -> copy(avatarVisible = checked)
                        R.id.edit_bookmark -> copy(bookmarkVisible = checked)
                        R.id.edit_badge -> copy(badgeVisible = checked)
                        else -> this
                    }
                }
            }
            overlaySize.addOnButtonCheckedListener { _, id, checked ->
                if (checked) {
                    val size =
                        when (id) {
                            R.id.size_small -> CardSize.SMALL
                            R.id.size_large -> CardSize.LARGE
                            else -> CardSize.MEDIUM
                        }
                    updateStyle {
                        when (elements.checkedButtonId) {
                            R.id.edit_avatar -> copy(avatarSize = size)
                            R.id.edit_bookmark -> copy(bookmarkSize = size)
                            R.id.edit_badge -> copy(badgeSize = size)
                            else -> this
                        }
                    }
                }
            }
            bindSlider(overlayOpacity, R.string.card_style_opacity) { value ->
                val opacity = value.roundToInt()
                when (elements.checkedButtonId) {
                    R.id.edit_avatar -> copy(avatarOpacity = opacity)
                    R.id.edit_bookmark -> copy(bookmarkOpacity = opacity)
                    R.id.edit_badge -> copy(badgeOpacity = opacity)
                    else -> this
                }
            }
            bindSlider(overlayRadius, R.string.card_style_corner_radius) { value ->
                val radius = value / 100f
                when (elements.checkedButtonId) {
                    R.id.edit_avatar -> copy(avatarRadius = radius)
                    R.id.edit_bookmark -> copy(bookmarkRadius = radius)
                    R.id.edit_badge -> copy(badgeRadius = radius)
                    else -> this
                }
            }
            resetPosition.setOnClickListener {
                updateStyle {
                    when (elements.checkedButtonId) {
                        R.id.edit_avatar -> copy(avatarPosition = null, avatarDocked = false)
                        R.id.edit_bookmark -> copy(bookmarkPosition = null, bookmarkDocked = false)
                        R.id.edit_badge -> copy(badgePosition = null)
                        else -> this
                    }
                }
            }
            authorVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(authorVisible = checked) } }
            titleVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(titleVisible = checked) } }
        }

    private fun revealSelectedElement() =
        with(binding) {
            val button = elements.findViewById<View>(elements.checkedButtonId)
            val bounds = Rect(button.left, button.top, button.right, button.bottom)
            elementsScroll.requestChildRectangleOnScreen(elements, bounds, true)
        }

    private fun animatePanel() {
        panelAnimation?.cancel()
        val panel = binding.elementPanel
        if (panel.context.systemAnimationsEnabled()) {
            panel.alpha = 0f
            panelAnimation =
                SpringAnimation(panel, SpringAnimation.ALPHA).apply {
                    spring = panel.context.springForce(MaterialR.attr.motionSpringFastEffects).apply { finalPosition = 1f }
                    start()
                }
        } else {
            panel.alpha = 1f
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindDrag(
        overlay: View,
        target: Overlay,
        elementId: Int,
        label: Int,
    ) {
        overlay.contentDescription = getString(label)
        overlay.setOnClickListener { binding.elements.check(elementId) }
        overlay.isFocusable = true
        val image = binding.previewCard.image
        val slop = ViewConfiguration.get(overlay.context).scaledTouchSlop
        val snapDistance = 8.dp
        var pointer = MotionEvent.INVALID_POINTER_ID
        var startX = 0f
        var startY = 0f
        var grabX = 0f
        var grabY = 0f
        var anchor: CardPosition? = null
        var dock: CardDock? = null
        var position: CardPosition? = null
        var activeDockTargets = emptyList<CardDockTarget>()
        overlay.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!view.isClickable) return@setOnTouchListener false
                    pointer = event.getPointerId(0)
                    val screenPosition = IntArray(2)
                    view.getLocationOnScreen(screenPosition)
                    startX = screenPosition[0] + event.x
                    startY = screenPosition[1] + event.y
                    grabX = event.x - view.width / 2f
                    grabY = event.y - view.height / 2f
                    anchor = null
                    dock = null
                    position = null
                    activeDockTargets = dockTargets(target, appSettings.cardStyle.value)
                    view.parent.requestDisallowInterceptTouchEvent(true)
                }

                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointer)
                    if (index < 0) return@setOnTouchListener true
                    val screenPosition = IntArray(2)
                    view.getLocationOnScreen(screenPosition)
                    val x = screenPosition[0] + event.getX(index)
                    val y = screenPosition[1] + event.getY(index)
                    val dx = x - startX
                    val dy = y - startY
                    if (position != null || dx * dx + dy * dy > slop * slop) {
                        if (position == null) binding.elements.check(elementId)
                        val imagePosition = IntArray(2)
                        image.getLocationOnScreen(imagePosition)
                        val requested =
                            cardPositionOf(
                                x - grabX - imagePosition[0],
                                y - grabY - imagePosition[1],
                                image.width,
                                image.height,
                                view.width,
                                view.height,
                            )
                        val current = appSettings.cardStyle.value
                        val snap =
                            requested.snapCenter(
                                image.width,
                                image.height,
                                view.width,
                                view.height,
                                snapDistance,
                                activeDockTargets,
                            )
                        if ((snap.anchor != null && snap.anchor != anchor) || (snap.dock != null && snap.dock != dock)) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        anchor = snap.anchor
                        dock = snap.dock
                        position = snap.position
                        renderPreview(current.withOverlay(target, snap.position, snap.dock))
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                    if (event.getPointerId(event.actionIndex) == pointer) {
                        val next = position
                        if (next == null) view.performClick() else updateStyle { withOverlay(target, next, dock) }
                        pointer = MotionEvent.INVALID_POINTER_ID
                        view.parent.requestDisallowInterceptTouchEvent(false)
                    }

                MotionEvent.ACTION_CANCEL -> {
                    pointer = MotionEvent.INVALID_POINTER_ID
                    renderPreview(appSettings.cardStyle.value)
                    view.parent.requestDisallowInterceptTouchEvent(false)
                }
            }
            true
        }
    }

    private fun dockTargets(
        target: Overlay,
        style: CardStyle,
    ): List<CardDockTarget> {
        if ((!style.authorVisible && !style.titleVisible) || target == Overlay.BADGE) return emptyList()
        val image = binding.previewCard.image
        val bar = binding.previewCard.textBar
        if (bar.width == 0 || bar.height == 0) return emptyList()
        val rtl = bar.layoutDirection == View.LAYOUT_DIRECTION_RTL
        val barPosition = IntArray(2)
        val imagePosition = IntArray(2)
        bar.getLocationInWindow(barPosition)
        image.getLocationInWindow(imagePosition)
        val startPadding = if (rtl) bar.paddingRight else bar.paddingLeft
        val endPadding = if (rtl) bar.paddingLeft else bar.paddingRight
        val avatarCenterX =
            barPosition[0] +
                if (rtl) {
                    bar.width - startPadding - binding.previewCard.avatar.width / 2f
                } else {
                    startPadding +
                        binding.previewCard.avatar.width / 2f
                }
        val bookmarkSize = binding.previewCard.bookmarkSlot.width
        val bookmarkCenterX = barPosition[0] + if (rtl) endPadding + bookmarkSize / 2f else bar.width - endPadding - bookmarkSize / 2f
        val centerY = barPosition[1] + bar.height / 2f
        return when (target) {
            Overlay.AVATAR ->
                listOf(
                    CardDockTarget(
                        CardDock.AVATAR_START,
                        cardPositionOf(
                            avatarCenterX - imagePosition[0],
                            centerY - imagePosition[1],
                            image.width,
                            image.height,
                            binding.previewCard.avatar.width,
                            binding.previewCard.avatar.height,
                        ),
                    ),
                )
            Overlay.BOOKMARK ->
                listOf(
                    CardDockTarget(
                        CardDock.BOOKMARK_END,
                        cardPositionOf(
                            bookmarkCenterX - imagePosition[0],
                            centerY - imagePosition[1],
                            image.width,
                            image.height,
                            bookmarkSize,
                            bookmarkSize,
                        ),
                    ),
                )
            Overlay.BADGE -> emptyList()
        }
    }

    private fun CardStyle.withOverlay(
        overlay: Overlay,
        position: CardPosition,
        dock: CardDock?,
    ): CardStyle =
        when (overlay) {
            Overlay.AVATAR ->
                if (dock ==
                    CardDock.AVATAR_START
                ) {
                    copy(avatarDocked = true)
                } else {
                    copy(avatarPosition = position, avatarDocked = false)
                }
            Overlay.BOOKMARK ->
                if (dock ==
                    CardDock.BOOKMARK_END
                ) {
                    copy(bookmarkDocked = true)
                } else {
                    copy(bookmarkPosition = position, bookmarkDocked = false)
                }
            Overlay.BADGE -> copy(badgePosition = position)
        }

    private enum class Overlay { AVATAR, BOOKMARK, BADGE }

    private fun bindSlider(
        slider: Slider,
        label: Int,
        update: CardStyle.(Float) -> CardStyle,
    ) {
        val formatter = NumberFormat.getPercentInstance()
        var tracking = false
        slider.contentDescription = getString(label)
        slider.setLabelFormatter { formatter.format(it / 100.0) }
        slider.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            if (tracking) {
                renderPreview(appSettings.cardStyle.value.update(value))
            } else {
                updateStyle { update(value) }
            }
        }
        slider.addOnSliderTouchListener(
            object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {
                    tracking = true
                }

                override fun onStopTrackingTouch(slider: Slider) {
                    tracking = false
                    updateStyle { update(slider.value) }
                }
            },
        )
    }

    private fun updateStyle(update: CardStyle.() -> CardStyle) {
        if (!rendering) applyStyle(appSettings.cardStyle.value.update())
    }

    private fun applyStyle(style: CardStyle) {
        appSettings.setCardStyle(style)
        render(style)
    }

    private fun render(style: CardStyle) {
        renderPreview(style)
        renderControls(style)
    }

    private fun renderPreview(style: CardStyle) =
        with(binding) {
            requireNotNull(this@CardStyleFragment.previewCard).applyStyle(style)
            // The download ring can still be visible when the bookmark button is hidden.
            previewCard.bookmarkSlot.isClickable = style.bookmarkVisible
            previewCard.bookmarkSlot.isFocusable = style.bookmarkVisible
            when (CardStylePreset.matching(style)) {
                CardStylePreset.DEFAULT -> presets.check(R.id.preset_default)
                CardStylePreset.MINIMAL -> presets.check(R.id.preset_minimal)
                CardStylePreset.INFO_BAR -> presets.check(R.id.preset_info)
                null -> presets.clearCheck()
            }
        }

    private fun renderControls(style: CardStyle) =
        with(binding) {
            rendering = true
            textControls.isVisible = elements.checkedButtonId == R.id.edit_text
            overlayControls.isVisible = !textControls.isVisible
            when (elements.checkedButtonId) {
                R.id.edit_avatar -> renderOverlayControls(style.avatarVisible, style.avatarSize, style.avatarOpacity, style.avatarRadius)
                R.id.edit_bookmark ->
                    renderOverlayControls(style.bookmarkVisible, style.bookmarkSize, style.bookmarkOpacity, style.bookmarkRadius)
                R.id.edit_badge -> renderOverlayControls(style.badgeVisible, style.badgeSize, style.badgeOpacity, style.badgeRadius)
                R.id.edit_text -> {
                    authorVisible.isChecked = style.authorVisible
                    titleVisible.isChecked = style.titleVisible
                }
            }
            rendering = false
        }

    private fun renderOverlayControls(
        visible: Boolean,
        size: CardSize,
        opacity: Int,
        radius: Float,
    ) = with(binding) {
        overlayVisible.isChecked = visible
        overlayAdjustments.isVisible = visible
        overlaySize.check(
            when (size) {
                CardSize.SMALL -> R.id.size_small
                CardSize.MEDIUM -> R.id.size_medium
                CardSize.LARGE -> R.id.size_large
            },
        )
        overlayOpacity.value = opacity.toFloat()
        overlayRadius.value = radius * 100f
    }

    private companion object {
        const val SELECTED_ELEMENT = "selected_element"
    }
}

internal fun ViewIllustCardBinding.createWorkCardPreview(): WorkCard {
    image.setImageResource(R.drawable.ai)
    avatar.setImageResource(R.drawable.ultranity)
    avatar.isClickable = false
    bookmark.isClickable = false
    bookmark.isFocusable = false
    return WorkCard(this).apply {
        bindText(root.context.getString(R.string.card_preview_title), root.context.getString(R.string.card_preview_author))
        bindActions(bookmarked = true, followed = true)
        bindBadge("4")
        bindDownload(WorkDownloadState.Done)
    }
}
