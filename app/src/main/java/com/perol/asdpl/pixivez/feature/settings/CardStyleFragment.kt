package com.perol.asdpl.pixivez.feature.settings

import android.annotation.SuppressLint
import android.content.res.Configuration
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.slider.Slider
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.CardPosition
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentCardStyleBinding
import com.perol.asdpl.pixivez.databinding.ViewIllustCardBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.illust.list.CardDock
import com.perol.asdpl.pixivez.feature.illust.list.CardDockTarget
import com.perol.asdpl.pixivez.feature.illust.list.WorkCard
import com.perol.asdpl.pixivez.feature.illust.list.cardPositionOf
import com.perol.asdpl.pixivez.feature.illust.list.snapCenter
import com.perol.asdpl.pixivez.ui.common.dp
import kotlinx.coroutines.launch
import java.text.NumberFormat
import kotlin.math.roundToInt

class CardStyleFragment : Fragment(R.layout.fragment_card_style) {
    private var _binding: FragmentCardStyleBinding? = null
    private val binding get() = _binding!!
    private var previewCard: WorkCard? = null
    private var rendering = false

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentCardStyleBinding.bind(view)
        if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            binding.root.orientation = LinearLayout.HORIZONTAL
            binding.previewPanel.updateLayoutParams<LinearLayout.LayoutParams> {
                width = LinearLayout.LayoutParams.WRAP_CONTENT
            }
            binding.controlsScroll.updateLayoutParams<LinearLayout.LayoutParams> {
                width = 0
                height = LinearLayout.LayoutParams.MATCH_PARENT
            }
        }
        binding.controls.isSaveFromParentEnabled = false
        setupPreview()
        setupControls()
        render(appSettings.cardStyle.value)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                appSettings.cardStyle.collect(::render)
            }
        }
    }

    override fun onDestroyView() {
        previewCard = null
        _binding = null
        super.onDestroyView()
    }

    private fun setupPreview() {
        previewCard = binding.previewCard.createWorkCardPreview()
        bindDrag(binding.previewCard.avatar, Overlay.AVATAR)
        bindDrag(binding.previewCard.bookmarkSlot, Overlay.BOOKMARK)
        bindDrag(binding.previewCard.count, Overlay.BADGE)
    }

    private fun setupControls() {
        binding.avatarVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(avatarVisible = checked) } }
        binding.bookmarkVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(bookmarkVisible = checked) } }
        binding.authorVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(authorVisible = checked) } }
        binding.titleVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(titleVisible = checked) } }
        binding.badgeVisible.setOnCheckedChangeListener { _, checked -> updateStyle { copy(badgeVisible = checked) } }

        bindOpacity(binding.avatarOpacity, R.string.card_style_avatar_opacity) { copy(avatarOpacity = it) }
        bindOpacity(binding.bookmarkOpacity, R.string.card_style_bookmark_opacity) { copy(bookmarkOpacity = it) }
        bindOpacity(binding.badgeOpacity, R.string.card_style_badge_opacity) { copy(badgeOpacity = it) }
        bindRadius(binding.avatarRadius) { copy(avatarRadius = it) }
        bindRadius(binding.bookmarkRadius) { copy(bookmarkRadius = it) }
        bindRadius(binding.badgeRadius) { copy(badgeRadius = it) }
        bindSize(binding.avatarSize) { size -> updateStyle { copy(avatarSize = size) } }
        bindSize(binding.bookmarkSize) { size -> updateStyle { copy(bookmarkSize = size) } }
        bindSize(binding.badgeSize) { size -> updateStyle { copy(badgeSize = size) } }
        binding.resetPositions.setOnClickListener {
            updateStyle {
                copy(
                    avatarPosition = null,
                    avatarDocked = false,
                    bookmarkPosition = null,
                    bookmarkDocked = false,
                    badgePosition = null,
                )
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindDrag(
        overlay: View,
        target: Overlay,
    ) {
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
                        requireNotNull(previewCard).applyStyle(current.withOverlay(target, snap.position, snap.dock))
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                    if (event.getPointerId(event.actionIndex) == pointer) {
                        position?.let { next -> updateStyle { withOverlay(target, next, dock) } }
                        pointer = MotionEvent.INVALID_POINTER_ID
                        view.parent.requestDisallowInterceptTouchEvent(false)
                    }

                MotionEvent.ACTION_CANCEL -> {
                    pointer = MotionEvent.INVALID_POINTER_ID
                    requireNotNull(previewCard).applyStyle(appSettings.cardStyle.value)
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

    private fun bindOpacity(
        slider: Slider,
        label: Int,
        update: CardStyle.(Int) -> CardStyle,
    ) {
        val percent = NumberFormat.getPercentInstance()
        bindSlider(slider, getString(label), percent) { update(it.roundToInt()) }
    }

    private fun bindRadius(
        slider: Slider,
        update: CardStyle.(Float) -> CardStyle,
    ) {
        val percent = NumberFormat.getPercentInstance()
        bindSlider(slider, getString(R.string.card_style_corner_radius), percent) { update(it / 100f) }
    }

    private fun bindSlider(
        slider: Slider,
        description: String,
        formatter: NumberFormat,
        update: CardStyle.(Float) -> CardStyle,
    ) {
        var tracking = false
        slider.contentDescription = description
        slider.setLabelFormatter { formatter.format(it / 100.0) }
        slider.addOnChangeListener { _, value, fromUser ->
            if (!fromUser) return@addOnChangeListener
            if (tracking) {
                requireNotNull(previewCard).applyStyle(appSettings.cardStyle.value.update(value))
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

    private fun bindSize(
        group: MaterialButtonToggleGroup,
        update: (CardSize) -> Unit,
    ) {
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!rendering && isChecked) update(checkedId.cardSize())
        }
    }

    private fun Int.cardSize(): CardSize =
        when (this) {
            R.id.avatar_size_small, R.id.bookmark_size_small, R.id.badge_size_small -> CardSize.SMALL
            R.id.avatar_size_large, R.id.bookmark_size_large, R.id.badge_size_large -> CardSize.LARGE
            else -> CardSize.MEDIUM
        }

    private fun updateStyle(update: CardStyle.() -> CardStyle) {
        if (!rendering) appSettings.setCardStyle(appSettings.cardStyle.value.update())
    }

    private fun render(style: CardStyle) {
        rendering = true
        binding.avatarVisible.isChecked = style.avatarVisible
        binding.bookmarkVisible.isChecked = style.bookmarkVisible
        binding.authorVisible.isChecked = style.authorVisible
        binding.titleVisible.isChecked = style.titleVisible
        binding.badgeVisible.isChecked = style.badgeVisible
        binding.avatarOpacity.value = style.avatarOpacity.toFloat()
        binding.bookmarkOpacity.value = style.bookmarkOpacity.toFloat()
        binding.badgeOpacity.value = style.badgeOpacity.toFloat()
        binding.avatarRadius.value = style.avatarRadius * 100f
        binding.bookmarkRadius.value = style.bookmarkRadius * 100f
        binding.badgeRadius.value = style.badgeRadius * 100f
        binding.avatarSize.check(style.avatarSize.buttonId(Overlay.AVATAR))
        binding.bookmarkSize.check(style.bookmarkSize.buttonId(Overlay.BOOKMARK))
        binding.badgeSize.check(style.badgeSize.buttonId(Overlay.BADGE))
        binding.avatarOpacityLabel.isVisible = style.avatarVisible
        binding.avatarOpacity.isVisible = style.avatarVisible
        binding.avatarRadiusLabel.isVisible = style.avatarVisible
        binding.avatarRadius.isVisible = style.avatarVisible
        binding.avatarSize.isVisible = style.avatarVisible
        binding.bookmarkOpacityLabel.isVisible = style.bookmarkVisible
        binding.bookmarkOpacity.isVisible = style.bookmarkVisible
        binding.bookmarkRadiusLabel.isVisible = style.bookmarkVisible
        binding.bookmarkRadius.isVisible = style.bookmarkVisible
        binding.bookmarkSize.isVisible = style.bookmarkVisible
        binding.badgeOpacityLabel.isVisible = style.badgeVisible
        binding.badgeOpacity.isVisible = style.badgeVisible
        binding.badgeRadiusLabel.isVisible = style.badgeVisible
        binding.badgeRadius.isVisible = style.badgeVisible
        binding.badgeSize.isVisible = style.badgeVisible
        requireNotNull(previewCard).applyStyle(style)
        rendering = false
    }

    private fun CardSize.buttonId(overlay: Overlay): Int =
        when (this) {
            CardSize.SMALL ->
                when (overlay) {
                    Overlay.AVATAR -> R.id.avatar_size_small
                    Overlay.BOOKMARK -> R.id.bookmark_size_small
                    Overlay.BADGE -> R.id.badge_size_small
                }
            CardSize.MEDIUM ->
                when (overlay) {
                    Overlay.AVATAR -> R.id.avatar_size_medium
                    Overlay.BOOKMARK -> R.id.bookmark_size_medium
                    Overlay.BADGE -> R.id.badge_size_medium
                }
            CardSize.LARGE ->
                when (overlay) {
                    Overlay.AVATAR -> R.id.avatar_size_large
                    Overlay.BOOKMARK -> R.id.bookmark_size_large
                    Overlay.BADGE -> R.id.badge_size_large
                }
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
