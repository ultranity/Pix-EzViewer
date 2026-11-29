/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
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

package com.perol.asdpl.pixivez.feature.home.pixivision

import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.factory.sharedViewModel
import com.perol.asdpl.pixivez.databinding.ActivityPixivisionBinding
import com.perol.asdpl.pixivez.feature.illust.list.workGridColumns
import com.perol.asdpl.pixivez.feature.web.WebViewActivity
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

class PixivsionActivity : RinkActivity() {
    private lateinit var binding: ActivityPixivisionBinding
    private val viewmodel: PixivisionModel by sharedViewModel("pixivision")
    private lateinit var pixiVisionAdapter: PixiVisionAdapter
    private lateinit var footerAdapter: PagerFooterAdapter

    override fun applyContentInsets(content: View) {
        applySafeContentInsets(content, binding.recyclerviewPixivision)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPixivisionBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toobarPixivision)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        initbind()
        val state = viewmodel.pager.state.value
        if (state.loadState == LoadState.Idle && state.nextUrl == null) {
            viewmodel.onRefreshListener()
        }
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> {
                finishAfterTransition()
                return true
            }
        }
        return super.onOptionsItemSelected(item)
    }

    private fun initbind() {
        val columns = workGridColumns()
        pixiVisionAdapter =
            PixiVisionAdapter({ columns }, viewmodel.viewed) { article ->
                startActivity(
                    Intent(this, WebViewActivity::class.java)
                        .setAction("your.custom.action")
                        .putExtra("url", article.article_url),
                )
            }
        footerAdapter =
            PagerFooterAdapter {
                if (viewmodel.pager.state.value.loadState is LoadState.Error) {
                    viewmodel.retry()
                } else {
                    viewmodel.onLoadMoreBannerRequested()
                }
            }
        val loadMoreNearEnd =
            binding.recyclerviewPixivision.loadMoreNearEnd(
                canLoad = {
                    viewmodel.pager.state.value.loadState == LoadState.Idle &&
                        viewmodel.pager.state.value.nextUrl != null
                },
                loadMore = viewmodel::onLoadMoreBannerRequested,
            )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewmodel.pager.state.collect { state ->
                    binding.loading.isVisible = state.loadState == LoadState.LoadingFirst
                    pixiVisionAdapter.submitList(state.items) {
                        footerAdapter.render(state)
                        loadMoreNearEnd()
                    }
                }
            }
        }
        binding.recyclerviewPixivision.layoutManager =
            GridLayoutManager(this, columns).apply {
                spanSizeLookup =
                    object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int) = if (position >= pixiVisionAdapter.itemCount) spanCount else 1
                    }
            }
        binding.recyclerviewPixivision.adapter = ConcatAdapter(pixiVisionAdapter, footerAdapter)
    }
}
