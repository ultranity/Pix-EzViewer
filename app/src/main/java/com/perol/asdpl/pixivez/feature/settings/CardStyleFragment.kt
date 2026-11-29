package com.perol.asdpl.pixivez.feature.settings

import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.widget.LinearLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.transition.ChangeBounds
import androidx.transition.Fade
import androidx.transition.TransitionManager
import androidx.transition.TransitionSet
import com.google.android.material.button.MaterialButtonToggleGroup
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.CardCorner
import com.perol.asdpl.pixivez.data.CardDownloadStyle
import com.perol.asdpl.pixivez.data.CardSize
import com.perol.asdpl.pixivez.data.CardStyle
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentCardStyleBinding
import com.perol.asdpl.pixivez.feature.download.WorkDownloadState
import com.perol.asdpl.pixivez.feature.illust.list.WorkCard
import kotlinx.coroutines.launch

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
        render(appSettings.cardStyle.value, animate = false)

        val owner = viewLifecycleOwner
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                appSettings.cardStyle.collect { style -> render(style, animate = true) }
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
        bindCorner(binding.avatarCorner) { corner -> updateStyle { copy(avatarCorner = corner) } }
        bindCorner(binding.bookmarkCorner) { corner -> updateStyle { copy(bookmarkCorner = corner) } }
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

    private fun bindCorner(
        group: MaterialButtonToggleGroup,
        update: (CardCorner) -> Unit,
    ) {
        group.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!rendering && isChecked) {
                update(
                    when (checkedId) {
                        R.id.avatar_top_start, R.id.bookmark_top_start -> CardCorner.TOP_START
                        R.id.avatar_top_end, R.id.bookmark_top_end -> CardCorner.TOP_END
                        R.id.avatar_bottom_start, R.id.bookmark_bottom_start -> CardCorner.BOTTOM_START
                        else -> CardCorner.BOTTOM_END
                    },
                )
            }
        }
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

    private fun render(
        style: CardStyle,
        animate: Boolean,
    ) {
        rendering = true
        if (animate) {
            val transition =
                TransitionSet()
                    .addTransition(ChangeBounds())
                    .addTransition(Fade())
                    .setDuration(160)
            TransitionManager.beginDelayedTransition(binding.previewContainer, transition)
        }
        binding.avatarVisible.isChecked = style.avatarVisible
        binding.bookmarkVisible.isChecked = style.bookmarkVisible
        binding.authorVisible.isChecked = style.authorVisible
        binding.titleVisible.isChecked = style.titleVisible
        binding.avatarCorner.check(style.avatarCorner.buttonId(avatar = true))
        binding.bookmarkCorner.check(style.bookmarkCorner.buttonId(avatar = false))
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
        binding.avatarCorner.isVisible = style.avatarVisible
        binding.avatarSize.isVisible = style.avatarVisible
        binding.bookmarkCorner.isVisible = style.bookmarkVisible
        binding.bookmarkSize.isVisible = style.bookmarkVisible
        requireNotNull(previewCard).applyStyle(style)
        rendering = false
    }

    private fun CardCorner.buttonId(avatar: Boolean): Int =
        when (this) {
            CardCorner.TOP_START -> if (avatar) R.id.avatar_top_start else R.id.bookmark_top_start
            CardCorner.TOP_END -> if (avatar) R.id.avatar_top_end else R.id.bookmark_top_end
            CardCorner.BOTTOM_START -> if (avatar) R.id.avatar_bottom_start else R.id.bookmark_bottom_start
            CardCorner.BOTTOM_END -> if (avatar) R.id.avatar_bottom_end else R.id.bookmark_bottom_end
        }

    private fun CardSize.buttonId(avatar: Boolean): Int =
        when (this) {
            CardSize.SMALL -> if (avatar) R.id.avatar_size_small else R.id.bookmark_size_small
            CardSize.MEDIUM -> if (avatar) R.id.avatar_size_medium else R.id.bookmark_size_medium
            CardSize.LARGE -> if (avatar) R.id.avatar_size_large else R.id.bookmark_size_large
        }
}
