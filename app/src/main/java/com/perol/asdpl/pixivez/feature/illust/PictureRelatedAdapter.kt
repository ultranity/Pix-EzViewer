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

package com.perol.asdpl.pixivez.feature.illust

import android.app.Activity
import android.app.ActivityOptions
import android.content.Context
import android.util.Pair
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.ViewPicturexRelatedBinding
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.PagerState

internal class PictureRelatedAdapter(
    private val mContext: Context,
    onLoadMore: () -> Unit,
) : RecyclerView.Adapter<PictureRelatedAdapter.Holder>() {
    class Holder(
        val binding: ViewPicturexRelatedBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    override fun getItemCount() = 1

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding = ViewPicturexRelatedBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        val columns = 1 + 2 * mContext.resources.configuration.orientation
        binding.root.layoutManager =
            GridLayoutManager(mContext, columns).apply {
                spanSizeLookup =
                    object : GridLayoutManager.SpanSizeLookup() {
                        override fun getSpanSize(position: Int) = if (position >= relatedPictureAdapter.itemCount) columns else 1
                    }
            }
        return Holder(binding)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        if (holder.binding.root.adapter == null) {
            holder.binding.root.adapter = ConcatAdapter(relatedPictureAdapter, relatedFooterAdapter)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.binding.root.adapter = null
    }

    private val relatedFooterAdapter = PagerFooterAdapter(onLoadMore)

    private val relatedPictureAdapter =
        SquareMediumAdapter(R.layout.view_relatedpic_item) { view, illust, items ->
            val position = items.indexOfFirst { it.id == illust.id }
            if (position >= 0) {
                val options =
                    if (appSettings.animation) {
                        ActivityOptions
                            .makeSceneTransitionAnimation(
                                mContext as Activity,
                                Pair(view, "mainimage"),
                            ).toBundle()
                    } else {
                        null
                    }
                PictureActivity.start(
                    mContext,
                    items.map { it.id }.toIntArray(),
                    position,
                    squareThumbHint = true,
                    options = options,
                )
            }
        }

    fun render(
        items: List<Illust>,
        state: PagerState<Illust>,
    ) {
        relatedPictureAdapter.submitList(items)
        relatedFooterAdapter.render(state, showInitialLoading = true)
    }
}
