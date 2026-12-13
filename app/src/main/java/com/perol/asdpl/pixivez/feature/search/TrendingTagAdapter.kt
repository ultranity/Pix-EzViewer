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

package com.perol.asdpl.pixivez.feature.search

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.databinding.ViewTrendingtagItemBinding
import com.perol.asdpl.pixivez.feature.illust.list.squareThumbnail
import com.google.android.material.R as MaterialR

internal class TrendingTagAdapter(
    private val onClick: (TrendingTag) -> Unit,
    private val onLongClick: (TrendingTag, Int, View) -> Unit,
) : ListAdapter<TrendingTag, TrendingTagAdapter.Holder>(Diff) {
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

    internal class Holder(
        private val binding: ViewTrendingtagItemBinding,
        onClick: (TrendingTag) -> Unit,
        onLongClick: (TrendingTag, Int, View) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: TrendingTag? = null

        init {
            binding.trendingTagCard.setOnClickListener { item?.let(onClick) }
            binding.trendingTagCard.setOnLongClickListener {
                val position = bindingAdapterPosition
                val tag = item
                if (tag != null && position != RecyclerView.NO_POSITION) {
                    onLongClick(tag, position, binding.trendingTagCard)
                    true
                } else {
                    false
                }
            }
        }

        fun bind(tag: TrendingTag) {
            item = tag
            binding.textviewTag.text = tag.name
            binding.textviewTagTranslated.text = tag.translatedName.orEmpty()
            binding.textviewTagTranslated.visibility = if (tag.translatedName.isNullOrBlank()) View.GONE else View.VISIBLE
            binding.trendingTagCard.contentDescription = listOfNotNull(tag.name, tag.translatedName).joinToString(", ")

            val inverseSurface = MaterialColors.getColor(binding.root, MaterialR.attr.colorSurfaceInverse)
            binding.scrim.background =
                GradientDrawable(
                    GradientDrawable.Orientation.TOP_BOTTOM,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(inverseSurface, 0),
                        inverseSurface,
                    ),
                )

            val placeholder = MaterialColors.getColor(binding.root, MaterialR.attr.colorSurfaceContainerHigh).toDrawable()
            Glide
                .with(binding.imageviewTrendingtag)
                .squareThumbnail(tag.imageUrl)
                .placeholder(placeholder)
                .into(binding.imageviewTrendingtag)
        }
    }

    private object Diff : DiffUtil.ItemCallback<TrendingTag>() {
        override fun areItemsTheSame(
            oldItem: TrendingTag,
            newItem: TrendingTag,
        ) = oldItem.name == newItem.name

        override fun areContentsTheSame(
            oldItem: TrendingTag,
            newItem: TrendingTag,
        ) = oldItem == newItem
    }
}
