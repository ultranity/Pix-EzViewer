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

package com.perol.asdpl.pixivez.feature.user

import android.app.Activity
import android.app.ActivityOptions
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.ViewUsershowItemBinding

class UsersAdapter : ListAdapter<User, UsersAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder =
        Holder(
            ViewUsershowItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
        )

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    override fun onViewRecycled(holder: Holder) {
        holder.recycle()
        super.onViewRecycled(holder)
    }

    class Holder(
        private val binding: ViewUsershowItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var user: User? = null

        init {
            binding.root.setOnClickListener { view ->
                val item = user ?: return@setOnClickListener
                if (bindingAdapterPosition == RecyclerView.NO_POSITION) return@setOnClickListener
                val options =
                    if (appSettings.animation) {
                        ActivityOptions
                            .makeSceneTransitionAnimation(
                                view.context as Activity,
                                view,
                                "shared_element_container",
                            ).toBundle()
                    } else {
                        null
                    }
                UserMActivity.start(view.context, item, options)
            }
        }

        fun bind(item: User) {
            user = item
            binding.textviewUsershowname.text = item.name
            Glide
                .with(binding.root)
                .load(item.profile_image_urls.medium)
                .circleCrop()
                .transition(withCrossFade())
                .into(binding.imageviewUsershow)
        }

        fun recycle() {
            user = null
            Glide.with(binding.root).clear(binding.imageviewUsershow)
        }
    }

    private object Diff : DiffUtil.ItemCallback<User>() {
        override fun areItemsTheSame(
            oldItem: User,
            newItem: User,
        ) = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: User,
            newItem: User,
        ) = oldItem === newItem
    }
}
