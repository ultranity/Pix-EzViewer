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

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.feature.illust.list.squareThumbnail

class SquareMediumAdapter(
    private val layoutResId: Int,
    private val onClick: (View, Illust, List<Illust>) -> Unit,
) : ListAdapter<Illust, SquareMediumAdapter.Holder>(DIFF) {
    class Holder(
        private val image: ImageView,
    ) : RecyclerView.ViewHolder(image) {
        private var illust: Illust? = null

        init {
            itemView.setOnClickListener { view ->
                val adapter = bindingAdapter as? SquareMediumAdapter
                if (bindingAdapterPosition != RecyclerView.NO_POSITION && adapter != null) {
                    illust?.let { adapter.onClick(view, it, adapter.currentList) }
                }
            }
        }

        fun bind(
            item: Illust,
            position: Int,
        ) {
            illust = item
            Glide
                .with(image.context)
                .squareThumbnail(item.meta[0].square_medium)
                .placeholder(if (position % 2 != 0) R.color.transparent else R.color.gray)
                .transition(withCrossFade())
                .into(image)
        }

        fun clear() {
            illust = null
            Glide.with(image.context.applicationContext).clear(image)
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val image = LayoutInflater.from(parent.context).inflate(layoutResId, parent, false) as ImageView
        return Holder(image)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position), position)

    override fun getItemViewType(position: Int) = layoutResId

    override fun onViewRecycled(holder: Holder) {
        super.onViewRecycled(holder)
        holder.clear()
    }

    companion object {
        internal val DIFF =
            object : DiffUtil.ItemCallback<Illust>() {
                override fun areItemsTheSame(
                    oldItem: Illust,
                    newItem: Illust,
                ) = oldItem.id == newItem.id

                override fun areContentsTheSame(
                    oldItem: Illust,
                    newItem: Illust,
                ) = oldItem === newItem || oldItem.meta[0].square_medium == newItem.meta[0].square_medium
            }
    }
}
