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

package com.perol.asdpl.pixivez.feature.user

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.data.model.BookmarkTagsBean
import com.perol.asdpl.pixivez.databinding.ViewTagsShowItemBinding

class TagsShowAdapter(
    private val onTagClick: (BookmarkTagsBean) -> Unit,
) : ListAdapter<BookmarkTagsBean, TagsShowAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ViewTagsShowItemBinding.inflate(LayoutInflater.from(parent.context), parent, false), onTagClick)

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    class Holder(
        private val binding: ViewTagsShowItemBinding,
        onTagClick: (BookmarkTagsBean) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: BookmarkTagsBean? = null

        init {
            binding.root.setOnClickListener { item?.let(onTagClick) }
        }

        fun bind(tag: BookmarkTagsBean) {
            item = tag
            binding.textviewTagName.text = tag.name
            binding.textviewTagNum.text = tag.count.toString()
        }
    }

    private object Diff : DiffUtil.ItemCallback<BookmarkTagsBean>() {
        override fun areItemsTheSame(
            oldItem: BookmarkTagsBean,
            newItem: BookmarkTagsBean,
        ) = oldItem.name == newItem.name

        override fun areContentsTheSame(
            oldItem: BookmarkTagsBean,
            newItem: BookmarkTagsBean,
        ) = oldItem == newItem
    }
}
