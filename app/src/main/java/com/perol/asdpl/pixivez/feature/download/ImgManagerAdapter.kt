/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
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

package com.perol.asdpl.pixivez.feature.download

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.databinding.ViewImgmanagerItemBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil

class ImgManagerAdapter(
    private val onClick: (ImgManagerRow, Int) -> Unit,
    private val onCheckedChanged: (ImgManagerRow, Boolean) -> Unit,
) : ListAdapter<ImgManagerRow, ImgManagerAdapter.Holder>(DIFF) {
    class Holder(
        val binding: ViewImgmanagerItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: ImgManagerRow? = null
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(
        ViewImgmanagerItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
    ).also { holder ->
        holder.binding.root.setOnClickListener {
            val position = holder.bindingAdapterPosition
            if (position != RecyclerView.NO_POSITION) holder.item?.let { onClick(it, position) }
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.item = item
        val binding = holder.binding
        Glide
            .with(binding.itemImg.context)
            .load(if (item.isDirectory) R.drawable.ic_action_folder else item.uri)
            .placeholder(ThemeUtil.HALF_TRANS.toDrawable())
            .into(binding.itemImg)
        binding.itemName.text = item.name
        binding.itemPid.text = item.pid?.toString().orEmpty()
        binding.itemPart.text = item.part
        binding.itemTime.text = item.time
        binding.itemSize.text = item.size
        binding.itemTarget.text = item.target.orEmpty()
        binding.itemCheck.setOnCheckedChangeListener(null)
        binding.itemCheck.isEnabled = item.pid != null
        binding.itemCheck.visibility = if (item.pid != null) View.VISIBLE else View.GONE
        binding.itemCheck.isChecked = item.checked
        binding.itemCheck.setOnCheckedChangeListener { _, checked ->
            if (holder.bindingAdapterPosition != RecyclerView.NO_POSITION) {
                holder.item?.let { onCheckedChanged(it, checked) }
            }
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.item = null
        Glide.with(holder.binding.root.context.applicationContext).clear(holder.binding.itemImg)
        super.onViewRecycled(holder)
    }

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<ImgManagerRow>() {
                override fun areItemsTheSame(
                    oldItem: ImgManagerRow,
                    newItem: ImgManagerRow,
                ) = oldItem.uri == newItem.uri

                override fun areContentsTheSame(
                    oldItem: ImgManagerRow,
                    newItem: ImgManagerRow,
                ) = oldItem == newItem
            }
    }
}
