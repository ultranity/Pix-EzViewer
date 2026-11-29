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
import com.perol.asdpl.pixivez.data.CardDownloadStyle
import com.perol.asdpl.pixivez.data.CardPosition
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentCardStyleBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.illust.list.WorkCard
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

        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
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
        binding.previewCard.image.setImageResource(R.drawable.ai)
        binding.previewCard.avatar.setImageResource(R.drawable.ultranity)
        binding.previewCard.avatar.isClickable = false
        binding.previewCard.bookmark.isClickable = false
        binding.previewCard.bookmark.isFocusable = false
        binding.previewCard.count.text = "4"
        binding.previewCard.count.isVisible = true
        previewCard =
            WorkCard(binding.previewCard).apply {
                bindText(getString(R.string.card_preview_title), getString(R.string.card_preview_author))
                bindActions(bookmarked = false, followed = false)
                bindDownload(WorkDownloadState.Done)
            }
        bindDrag(binding.previewCard.avatar) { copy(avatarPosition = it) }
        bindDrag(binding.previewCard.bookmark) { copy(bookmarkPosition = it) }
    }

    private fun setupControls() {
        binding.avatarVisible.setOnCheckedChangeListener { _, checked ->
            updateStyle { copy(avatarVisible = checked) }
        }
        binding.bookmarkVisible.setOnCheckedChangeListener { _, checked ->
            updateStyle { copy(bookmarkVisible = checked) }
        }
        binding.authorVisible.setOnCheckedChangeListener { _, checked ->
            updateStyle { copy(authorVisible = checked) }
        }
        binding.titleVisible.setOnCheckedChangeListener { _, checked ->
            updateStyle { copy(titleVisible = checked) }
        }
        bindOpacity(binding.avatarOpacity, R.string.card_style_avatar_opacity) { copy(avatarOpacity = it) }
        bindOpacity(binding.bookmarkOpacity, R.string.card_style_bookmark_opacity) { copy(bookmarkOpacity = it) }
        binding.resetPositions.setOnClickListener {
            updateStyle {
                copy(
                    avatarPosition = CardStyle.DEFAULT_AVATAR_POSITION,
                    bookmarkPosition = CardStyle.DEFAULT_BOOKMARK_POSITION,
                )
            }
        }
        bindSize(binding.avatarSize) { size -> updateStyle { copy(avatarSize = size) } }
        bindSize(binding.bookmarkSize) { size -> updateStyle { copy(bookmarkSize = size) } }
        binding.downloadStyle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!rendering && isChecked) {
                updateStyle {
                    copy(
                        downloadStyle =
                            if (checkedId == R.id.download_style_ring) CardDownloadStyle.RING else CardDownloadStyle.DONE_ONLY,
                    )
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun bindDrag(
        overlay: View,
        update: CardStyle.(CardPosition) -> CardStyle,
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
        var position: CardPosition? = null
        overlay.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pointer = event.getPointerId(0)
                    startX = event.x + view.x
                    startY = event.y + view.y
                    grabX = event.x - view.width / 2f
                    grabY = event.y - view.height / 2f
                    anchor = null
                    position = null
                    view.parent.requestDisallowInterceptTouchEvent(true)
                }

                MotionEvent.ACTION_MOVE -> {
                    val index = event.findPointerIndex(pointer)
                    if (index < 0) return@setOnTouchListener true
                    val x = event.getX(index) + view.x
                    val y = event.getY(index) + view.y
                    val dx = x - startX
                    val dy = y - startY
                    if (position != null || dx * dx + dy * dy > slop * slop) {
                        val requested = CardPosition((x - image.left - grabX) / image.width, (y - image.top - grabY) / image.height)
                        val snapped = requested.snapCenter(image.width, image.height, view.width, snapDistance)
                        if (snapped.anchor != null && snapped.anchor != anchor) {
                            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        }
                        anchor = snapped.anchor
                        position = snapped.position
                        requireNotNull(previewCard).applyStyle(appSettings.cardStyle.value.update(snapped.position))
                    }
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP ->
                    if (event.getPointerId(event.actionIndex) == pointer) {
                        position?.let { next -> updateStyle { update(next) } }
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

    private fun bindOpacity(
        slider: Slider,
        label: Int,
        update: CardStyle.(Int) -> CardStyle,
    ) {
        val percent = NumberFormat.getPercentInstance()
        var tracking = false
        slider.contentDescription = getString(label)
        slider.setLabelFormatter { percent.format(it / 100.0) }
        slider.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                if (tracking) {
                    requireNotNull(previewCard).applyStyle(appSettings.cardStyle.value.update(value.roundToInt()))
                } else {
                    updateStyle { update(value.roundToInt()) }
                }
            }
        }
        slider.addOnSliderTouchListener(
            object : Slider.OnSliderTouchListener {
                override fun onStartTrackingTouch(slider: Slider) {
                    tracking = true
                }

                override fun onStopTrackingTouch(slider: Slider) {
                    tracking = false
                    updateStyle { update(slider.value.roundToInt()) }
                }
            },
        )
    }

    private fun bindSize(
        group: MaterialButtonToggleGroup,
        update: (CardSize) -> Unit,
    ) {
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!rendering && isChecked) {
                update(
                    when (checkedId) {
                        R.id.avatar_size_small, R.id.bookmark_size_small -> CardSize.SMALL
                        R.id.avatar_size_large, R.id.bookmark_size_large -> CardSize.LARGE
                        else -> CardSize.MEDIUM
                    },
                )
            }
        }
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
        binding.avatarOpacity.value = style.avatarOpacity.toFloat()
        binding.bookmarkOpacity.value = style.bookmarkOpacity.toFloat()
        binding.avatarSize.check(style.avatarSize.buttonId(avatar = true))
        binding.bookmarkSize.check(style.bookmarkSize.buttonId(avatar = false))
        binding.downloadStyle.check(
            if (style.downloadStyle ==
                CardDownloadStyle.RING
            ) {
                R.id.download_style_ring
            } else {
                R.id.download_done_only
            },
        )
        binding.avatarOpacityLabel.isVisible = style.avatarVisible
        binding.avatarOpacity.isVisible = style.avatarVisible
        binding.avatarSize.isVisible = style.avatarVisible
        binding.bookmarkOpacityLabel.isVisible = style.bookmarkVisible
        binding.bookmarkOpacity.isVisible = style.bookmarkVisible
        binding.bookmarkSize.isVisible = style.bookmarkVisible
        requireNotNull(previewCard).applyStyle(style)
        rendering = false
    }

    private fun CardSize.buttonId(avatar: Boolean): Int =
        when (this) {
            CardSize.SMALL -> if (avatar) R.id.avatar_size_small else R.id.bookmark_size_small
            CardSize.MEDIUM -> if (avatar) R.id.avatar_size_medium else R.id.bookmark_size_medium
            CardSize.LARGE -> if (avatar) R.id.avatar_size_large else R.id.bookmark_size_large
        }
}
