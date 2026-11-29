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

package com.perol.asdpl.pixivez.feature.settings

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.data.entity.HistoryEntity
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewHistoryItemBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil

class HistoryAdapter(
    private val onClick: (HistoryEntity, View) -> Unit,
    private val onLongClick: (HistoryEntity) -> Unit,
) : ListAdapter<HistoryEntity, HistoryAdapter.Holder>(DIFF) {
    class Holder(
        val binding: ViewHistoryItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: HistoryEntity? = null
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(
        ViewHistoryItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    ).also { holder ->
        holder.binding.root.setOnClickListener { view ->
            if (holder.bindingAdapterPosition != RecyclerView.NO_POSITION) {
                holder.item?.let { onClick(it, view) }
            }
        }
        holder.binding.root.setOnLongClickListener {
            val item = holder.item ?: return@setOnLongClickListener false
            if (holder.bindingAdapterPosition == RecyclerView.NO_POSITION) return@setOnLongClickListener false
            onLongClick(item)
            true
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.item = item
        val context = holder.binding.root.context
        Glide
            .with(context)
            .load(item.thumb)
            .placeholder(ThemeUtil.HALF_TRANS.toDrawable())
            .into(holder.binding.itemImg)
        holder.binding.title.text = item.title
        holder.binding.title.setTextColor(
            if (item.isUser) context.workHighlightColor() else ThemeUtil.getTextColorPrimary(context),
        )
    }

    override fun onViewRecycled(holder: Holder) {
        holder.item = null
        Glide.with(holder.itemView.context.applicationContext).clear(holder.binding.itemImg)
        super.onViewRecycled(holder)
    }

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<HistoryEntity>() {
                override fun areItemsTheSame(
                    oldItem: HistoryEntity,
                    newItem: HistoryEntity,
                ) = oldItem.id == newItem.id && oldItem.isUser == newItem.isUser

                override fun areContentsTheSame(
                    oldItem: HistoryEntity,
                    newItem: HistoryEntity,
                ) = oldItem.title == newItem.title && oldItem.thumb == newItem.thumb && oldItem.isUser == newItem.isUser
            }
    }
}
