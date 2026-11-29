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

package com.perol.asdpl.pixivez.feature.illust

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.data.model.TagsBean
import com.perol.asdpl.pixivez.databinding.ViewTagsItemBinding

class TagsAdapter(
    private val onChecked: (String, Boolean) -> Unit,
) : ListAdapter<TagsBean, TagsAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ViewTagsItemBinding.inflate(LayoutInflater.from(parent.context), parent, false), onChecked)

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: Holder) {
        holder.item = null
        super.onViewRecycled(holder)
    }

    class Holder(
        private val binding: ViewTagsItemBinding,
        private val onChecked: (String, Boolean) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: TagsBean? = null
        private val listener =
            android.widget.CompoundButton.OnCheckedChangeListener { _, checked ->
                if (bindingAdapterPosition != RecyclerView.NO_POSITION) {
                    item?.let { onChecked(it.name, checked) }
                }
            }

        fun bind(item: TagsBean) {
            this.item = item
            binding.textview.text = item.name
            binding.checkBox.setOnCheckedChangeListener(null)
            binding.checkBox.isChecked = item.is_registered
            binding.checkBox.setOnCheckedChangeListener(listener)
        }
    }

    private object Diff : DiffUtil.ItemCallback<TagsBean>() {
        override fun areItemsTheSame(
            oldItem: TagsBean,
            newItem: TagsBean,
        ) = oldItem.name == newItem.name

        override fun areContentsTheSame(
            oldItem: TagsBean,
            newItem: TagsBean,
        ) = oldItem == newItem
    }
}
