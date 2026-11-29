package com.perol.asdpl.pixivez.feature.illust

import android.content.Context
import android.os.Bundle
import android.view.View
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.viewpager.widget.ViewPager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseVBFragment
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.FragmentZoomBinding
import com.perol.asdpl.pixivez.networks.ServiceFactory
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString

// zoom pic for viewing when clicked
class ZoomFragment : BaseVBFragment<FragmentZoomBinding>() {
    override fun loadData() {
    }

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
        var illust =
            ServiceFactory.gson.decodeFromString<Illust>(
                requireArguments().getString(ARG_ILLUST)!!,
            )
        illust = IllustCacheRepo.update(illust.id, illust)
        val num = requireArguments().getInt("num", 0)
        val zoomPagerAdapter = ZoomPagerAdapter(requireContext(), illust)
        val size = illust.meta.size
        binding.textviewZoom.text = getString(R.string.fractional, 1, size)
        binding.viewpageZoom.adapter = zoomPagerAdapter
        binding.viewpageZoom.addOnPageChangeListener(
            object : ViewPager.OnPageChangeListener {
                override fun onPageScrolled(
                    position: Int,
                    positionOffset: Float,
                    positionOffsetPixels: Int,
                ) {
                }

                override fun onPageSelected(position: Int) {
                    binding.viewpageZoom.tag = position
                    binding.textviewZoom.text = getString(R.string.fractional, position + 1, size)
                }

                override fun onPageScrollStateChanged(state: Int) {
                }
            },
        )
        binding.viewpageZoom.currentItem = num
    }

    override fun onDestroyView() {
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
