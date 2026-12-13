package com.perol.asdpl.pixivez.feature.illust

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager.widget.ViewPager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseVBFragment
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.workBookmarkColor
import com.perol.asdpl.pixivez.databinding.FragmentZoomBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.networks.ServiceFactory
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.dp
import kotlinx.coroutines.launch
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

// Full-screen zoomable viewer with toggleable HUD, swipe-down dismiss, and adjacent-page preload.
class ZoomFragment : BaseVBFragment<FragmentZoomBinding>() {
    private var zoomPagerAdapter: ZoomPagerAdapter? = null
    private var hudVisible = true
    private lateinit var illust: Illust

    override fun loadData() = Unit

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        (requireActivity() as FragmentActivity).apply {
            hideAppBar()
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        val decoded =
            ServiceFactory.gson.decodeFromString<Illust>(
                requireArguments().getString(ARG_ILLUST)!!,
            )
        illust = IllustCacheRepo.update(decoded.id, decoded)
        val size = illust.meta.size
        val initialPosition = requireArguments().getInt("num", 0).coerceIn(0, (size - 1).coerceAtLeast(0))

        val adapter =
            ZoomPagerAdapter(
                context = requireContext(),
                illust = illust,
                onToggleHud = ::toggleHud,
                onDismissProgress = ::updateBackdropAlpha,
                onDismiss = { activity?.finish() },
            )
        zoomPagerAdapter = adapter

        binding.zoomTitle.text = illust.title
        binding.textviewZoom.isVisible = size > 1
        binding.textviewZoom.text = getString(R.string.fractional, initialPosition + 1, size)
        renderBookmarkState(illust.is_bookmarked)

        binding.zoomBack.setOnClickListener { activity?.finish() }
        binding.zoomBookmark.setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            WorkActions.toggleBookmark(illust, ActionSource.Detail)
        }
        binding.zoomDownload.setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            val page = binding.viewpageZoom.currentItem
            val file = adapter.currentFile(page)
            if (file != null) {
                WorkActions.download(binding.root, illust, ActionSource.Detail) {
                    Works.imageDownloadWithFile(illust, file, page)
                    null
                }
            } else {
                WorkActions.download(binding.root, illust, ActionSource.Detail) {
                    Works.imageDownloadParts(illust, listOf(page))
                }
            }
        }
        binding.zoomShare.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, illust.detailLink)
            startActivity(Intent.createChooser(send, getString(R.string.share)))
        }
        binding.zoomReset.setOnClickListener { btn ->
            btn.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            adapter.resetZoom(binding.viewpageZoom.currentItem)
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.zoomRoot) { _, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            binding.zoomTopBar.updatePadding(
                left = 8.dp + safe.left,
                top = 8.dp + safe.top,
                right = 8.dp + safe.right,
            )
            binding.zoomBottomBar.translationY = -safe.bottom.toFloat()
            insets
        }
        ViewCompat.requestApplyInsets(binding.zoomRoot)

        binding.viewpageZoom.offscreenPageLimit = 1
        binding.viewpageZoom.adapter = adapter
        binding.viewpageZoom.addOnPageChangeListener(
            object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    binding.viewpageZoom.tag = position
                    binding.textviewZoom.text = getString(R.string.fractional, position + 1, size)
                    adapter.preloadPage(position + 1)
                }
            },
        )
        binding.viewpageZoom.currentItem = initialPosition
        adapter.preloadPage(initialPosition + 1)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                IllustCacheRepo.changes.collect { change ->
                    if (change.id == illust.id) {
                        renderBookmarkState(change.bookmarked)
                    }
                }
            }
        }
    }

    private fun renderBookmarkState(bookmarked: Boolean) {
        binding.zoomBookmark.setIconResource(if (bookmarked) R.drawable.ic_love else R.drawable.ic_love_outline)
        val tint = if (bookmarked) requireContext().workBookmarkColor() else Color.WHITE
        binding.zoomBookmark.iconTint = ColorStateList.valueOf(tint)
    }

    private fun updateBackdropAlpha(dismissProgress: Float) {
        val alpha = ((1f - dismissProgress.coerceIn(0f, 1f)) * 255f).toInt().coerceIn(0, 255)
        binding.zoomRoot.setBackgroundColor(ColorUtils.setAlphaComponent(Color.BLACK, alpha))
        if (dismissProgress > 0.05f && hudVisible) {
            setHudVisible(false)
        }
    }

    private fun toggleHud() = setHudVisible(!hudVisible)

    private fun setHudVisible(visible: Boolean) {
        if (hudVisible == visible) return
        hudVisible = visible
        val targets = listOf(binding.zoomTopBar, binding.zoomBottomBar)
        val animate = requireContext().systemAnimationsEnabled()
        for (bar in targets) {
            bar.animate().cancel()
            if (visible) {
                bar.isVisible = true
                if (animate) {
                    bar.animate().alpha(1f).setDuration(180L).start()
                } else {
                    bar.alpha = 1f
                }
            } else {
                if (animate) {
                    bar
                        .animate()
                        .alpha(0f)
                        .setDuration(160L)
                        .withEndAction { bar.isVisible = false }
                        .start()
                } else {
                    bar.alpha = 0f
                    bar.isVisible = false
                }
            }
        }
    }

    override fun onDestroyView() {
        zoomPagerAdapter?.releaseAll()
        zoomPagerAdapter = null
        binding.viewpageZoom.adapter = null
        WindowCompat
            .getInsetsController(
                requireActivity().window,
                requireActivity().window.decorView,
            ).show(WindowInsetsCompat.Type.systemBars())
        super.onDestroyView()
    }

    companion object {
        private const val ARG_ILLUST = "illust"

        fun start(
            mContext: Context,
            position: Int,
            illust: Illust,
        ) {
            FragmentActivity.start(
                mContext,
                "Zoom",
                "",
                Bundle().apply {
                    putInt("num", position)
                    putString(ARG_ILLUST, ServiceFactory.gson.encodeToString(illust))
                },
            )
        }
    }
}
