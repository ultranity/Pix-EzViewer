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

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.databinding.ViewSpotlightItemBinding
import com.perol.asdpl.pixivez.feature.home.pixivision.Spotlight

class SpotlightAdapter(
    private val onIllustrationClick: (Spotlight) -> Unit,
    private val onUserClick: (Spotlight, android.view.View) -> Unit,
) : ListAdapter<Spotlight, SpotlightAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding =
            ViewSpotlightItemBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
        return Holder(binding, onIllustrationClick, onUserClick)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    class Holder(
        private val binding: ViewSpotlightItemBinding,
        onIllustrationClick: (Spotlight) -> Unit,
        onUserClick: (Spotlight, android.view.View) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: Spotlight? = null

        init {
            binding.itemImg.setOnClickListener { item?.let(onIllustrationClick) }
            binding.imageviewUser.setOnClickListener { view -> item?.let { onUserClick(it, view) } }
        }

        fun bind(spotlight: Spotlight) {
            item = spotlight
            binding.textviewNum.text =
                spotlight.illust.meta.size
                    .toString()
            binding.textviewNum.visibility =
                if (spotlight.illust.meta.size > 1) android.view.View.VISIBLE else android.view.View.GONE
            binding.textviewContext.text = spotlight.username
            binding.title.text = spotlight.title
            Glide
                .with(binding.itemImg)
                .load(spotlight.illust.meta[0].medium)
                .error(R.drawable.ai)
                .transition(withCrossFade())
                .into(binding.itemImg)
            Glide
                .with(binding.imageviewUser)
                .load(spotlight.illust.user.profile_image_urls.medium)
                .placeholder(R.mipmap.ic_noimage_foreground)
                .transition(withCrossFade())
                .circleCrop()
                .into(binding.imageviewUser)
        }
    }

    private object Diff : DiffUtil.ItemCallback<Spotlight>() {
        override fun areItemsTheSame(
            oldItem: Spotlight,
            newItem: Spotlight,
        ) = oldItem.illust.id == newItem.illust.id

        override fun areContentsTheSame(
            oldItem: Spotlight,
            newItem: Spotlight,
        ) = oldItem == newItem
    }
}
