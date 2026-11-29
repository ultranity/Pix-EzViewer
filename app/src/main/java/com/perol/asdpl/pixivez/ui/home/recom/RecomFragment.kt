/*
 * MIT License
 *
 * Copyright (c) 2023 ultranity
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.ui.home.recom

import android.app.Activity
import android.app.ActivityOptions
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.animation.AccelerateInterpolator
import android.view.animation.AnimationUtils
import android.view.animation.LayoutAnimationController
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.view.setPadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import com.chad.brvah.BaseQuickAdapter
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.factory.sharedViewModel
import com.perol.asdpl.pixivez.core.PicListFragment
import com.perol.asdpl.pixivez.core.ListSource
import com.perol.asdpl.pixivez.core.paging.LoadState
import com.perol.asdpl.pixivez.core.paging.renderPagerFooter
import com.perol.asdpl.pixivez.objects.dp
import com.perol.asdpl.pixivez.objects.screenWidthPx
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.ui.WebViewActivity
import com.perol.asdpl.pixivez.ui.home.pixivision.PixiVisionAdapter
import com.perol.asdpl.pixivez.ui.home.pixivision.PixivisionModel
import com.perol.asdpl.pixivez.ui.home.pixivision.PixivsionActivity
import com.perol.asdpl.pixivez.view.LinearItemDecoration
import com.perol.asdpl.pixivez.view.RepeatLayoutManager
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch


class RecomFragment : PicListFragment() {
    override val initialSource = ListSource.Recommend()

    private fun initViewModel() {
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                pixivisionModel.pager.state.collect { state ->
                    if (pixiVisionAdapter.data != state.items) {
                        pixiVisionAdapter.setNewInstance(state.items.toMutableList())
                    }
                    if (state.items.isNotEmpty() && spotlightView.layoutManager !is RepeatLayoutManager) {
                        spotlightView.setPadding(0)
                        spotlightView.layoutManager =
                            RepeatLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL)
                    }
                    pixiVisionAdapter.isAutoLoadMore = state.loadState == LoadState.Idle
                    pixiVisionAdapter.renderPagerFooter(state)
                }
            }
        }
    }

    private val pixivisionModel: PixivisionModel by sharedViewModel("pixivision")
    override fun requestFirstLoad() {
        pixivisionModel.onRefreshListener()
        super.requestFirstLoad()
    }

    private lateinit var headerLogo: View
    private lateinit var spotlightView: RecyclerView
    private lateinit var pixiVisionAdapter: PixiVisionAdapter
    override fun configSourceControls() {
        val current = viewModel.source as ListSource.Recommend
        headerBinding.imgBtnR.apply {
            setText(if (current.showNew) R.string.recommend else R.string.newwork)
            setIconResource(R.drawable.ic_menu_gallery)
            setTextColor(
                AppCompatResources.getColorStateList(
                    requireContext(),
                    com.google.android.material.R.color.mtrl_tabs_icon_color_selector_colored
                )
            )
        }
        headerBinding.imgBtnR.setOnClickListener {
            val source = viewModel.source as ListSource.Recommend
            val newSource = source.copy(showNew = !source.showNew)
            viewModel.refresh(newSource)
            headerBinding.imgBtnR.setText(if (newSource.showNew) R.string.recommend else R.string.newwork)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // pixivision
        spotlightView = LayoutInflater.from(requireContext())
            .inflate(R.layout.header_pixivision, null).rootView as RecyclerView
        headerLogo =
            LayoutInflater.from(requireContext()).inflate(R.layout.header_banner_empty, null)
        headerLogo.setOnClickListener {
            val options = if (PxEZApp.animationEnable) {
                ActivityOptions.makeSceneTransitionAnimation(
                    context as Activity,
                    Pair(headerLogo, "shared_element_container")
                ).toBundle()
            } else null
            startActivity(
                Intent(
                    context,
                    PixivsionActivity::class.java
                ).setAction("your.custom.action"), options
            )
        }
        pixiVisionAdapter = PixiVisionAdapter(
            R.layout.view_pixivision_item_small,
            null
        )
        initViewModel()
        listAdapter.apply {
            setItemAnimation(BaseQuickAdapter.AnimationType.SlideInBottom)
            stateRestorationPolicy = RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY
            headerWithEmptyEnable = true
            footerWithEmptyEnable = true
            addHeaderView(spotlightView, 0)
            //addHeaderView(headerLogo, 0)
        }
        pixiVisionAdapter.setHeaderView(headerLogo, orientation = RecyclerView.HORIZONTAL)
        //}
        spotlightView.addItemDecoration(LinearItemDecoration(4.dp))
        // spotlightView.setHasFixedSize(true)
        PagerSnapHelper().attachToRecyclerView(spotlightView)
        spotlightView.adapter = pixiVisionAdapter
        pixiVisionAdapter.setOnItemClickListener { adapter, view, position ->
            val intent = Intent(
                context,
                WebViewActivity::class.java
            ).setAction("your.custom.action")
            intent.putExtra("url", pixiVisionAdapter.data[position].article_url)
            startActivity(intent)
            view.findViewById<View>(R.id.pixivision_viewed).setBackgroundColor(Color.YELLOW)
        }
        val autoLoop = PxEZApp.instance.pre
            .getBoolean("banner_auto_loop", true)
        spotlightView.layoutManager =
            LinearLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL, false)
        if (!autoLoop) pixiVisionAdapter.setOnLoadMoreListener {
            if (pixivisionModel.pager.state.value.loadState is LoadState.Error) {
                pixivisionModel.retry()
            } else {
                pixivisionModel.onLoadMoreBannerRequested()
            }
        }
        //if (pixivisionModel.banners.value.isNullOrEmpty()){
        //    spotlightView.visibility = View.GONE
        //} else {
        //    headerLogo.visibility = View.GONE
        if (pixivisionModel.pager.state.value.items.isEmpty()) {
            headerLogo.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            val padding: Int = (screenWidthPx() - headerLogo.measuredWidth) / 2 - 20.dp
            spotlightView.setPadding(padding, 0, padding, 0)
        }
        /* reset layoutManager after data loaded to prevent flicker loop
        if (autoLoop) {
            // spotlightView.layoutManager = LoopingLayoutManager(requireContext(), LinearLayoutManager.HORIZONTAL)
            spotlightView.addItemDecoration(LinearItemDecoration(4.dp))
            PagerSnapHelper().attachToRecyclerView(spotlightView)
            // spotlightView.addItemDecoration(LinePagerIndicatorDecoration(headerNum = 0))
            // LoopingSnapHelper().attachToRecyclerView(spotlightView)
        } else {
            spotlightView.addItemDecoration(LinearItemDecoration(4.dp))
            PagerSnapHelper().attachToRecyclerView(spotlightView)
            LinearSnapHelper().attachToRecyclerView(spotlightView)
             CardScaleper(true).run{
                mCurrentItemOffset=393
                attachToRecyclerView(spotlightView)
             }*/
        spotlightView.layoutAnimation = LayoutAnimationController(
            AnimationUtils.loadAnimation(context, R.anim.right_in)
        ).apply {
            order = LayoutAnimationController.ORDER_NORMAL
            delay = 1f
            interpolator = AccelerateInterpolator(0.5f)
        }
    }
}
