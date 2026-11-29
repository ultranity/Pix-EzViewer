/*
 * MIT License
 *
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

package com.perol.asdpl.pixivez.feature.search

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.data.model.TrendTagsBean
import com.perol.asdpl.pixivez.databinding.ViewTrendingtagItemBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil

class TrendingTagAdapter(
    private val onClick: (TrendTagsBean) -> Unit,
    private val onLongClick: (TrendTagsBean, Int, android.view.View) -> Unit,
) : ListAdapter<TrendTagsBean, TrendingTagAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding =
            ViewTrendingtagItemBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
        return Holder(binding, onClick, onLongClick)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    class Holder(
        private val binding: ViewTrendingtagItemBinding,
        onClick: (TrendTagsBean) -> Unit,
        onLongClick: (TrendTagsBean, Int, android.view.View) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: TrendTagsBean? = null

        init {
            binding.root.setOnClickListener { item?.let(onClick) }
            binding.root.setOnLongClickListener {
                item?.let { onLongClick(it, bindingAdapterPosition, binding.root) }
                item != null
            }
        }

        fun bind(tag: TrendTagsBean) {
            item = tag
            binding.textviewTag.text = tag.tag
            Glide
                .with(binding.imageviewTrendingtag)
                .load(tag.illust.meta[0].square_medium)
                .placeholder(ThemeUtil.HALF_TRANS.toDrawable())
                .into(binding.imageviewTrendingtag)
        }
    }

    private object Diff : DiffUtil.ItemCallback<TrendTagsBean>() {
        override fun areItemsTheSame(
            oldItem: TrendTagsBean,
            newItem: TrendTagsBean,
        ) = oldItem.tag == newItem.tag

        override fun areContentsTheSame(
            oldItem: TrendTagsBean,
            newItem: TrendTagsBean,
        ) = oldItem == newItem
    }
}
