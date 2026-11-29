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

package com.perol.asdpl.pixivez.feature.user.list

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.data.model.UserPreviewsBean
import com.perol.asdpl.pixivez.data.workHighlightColor
import com.perol.asdpl.pixivez.databinding.ViewUserListItemBinding
import com.perol.asdpl.pixivez.feature.illust.SquareMediumAdapter
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.ui.common.dp

class UserListAdapter(
    private val onOpenUser: (View, User) -> Unit,
    private val onOpenIllust: (View, Illust, List<Illust>) -> Unit,
) : ListAdapter<UserPreviewRow, UserListAdapter.Holder>(DIFF) {
    companion object {
        const val ITEM_WIDTH: Int = 400
        val itemWidthPx: Int = 400.dp

        internal val DIFF =
            object : DiffUtil.ItemCallback<UserPreviewRow>() {
                override fun areItemsTheSame(
                    oldItem: UserPreviewRow,
                    newItem: UserPreviewRow,
                ) = oldItem.preview.user.id == newItem.preview.user.id

                override fun areContentsTheSame(
                    oldItem: UserPreviewRow,
                    newItem: UserPreviewRow,
                ) = oldItem == newItem

                override fun getChangePayload(
                    oldItem: UserPreviewRow,
                    newItem: UserPreviewRow,
                ): Any? = if (oldItem.preview === newItem.preview) FollowChanged else null
            }

        internal object FollowChanged
    }

    private val thumbnailsPool = RecyclerView.RecycledViewPool()

    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    class Holder(
        private val binding: ViewUserListItemBinding,
        thumbnailsPool: RecyclerView.RecycledViewPool,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var preview: UserPreviewsBean? = null
        private val thumbnails =
            SquareMediumAdapter(R.layout.view_user_illust_item) { view, illust, items ->
                if (bindingAdapterPosition != RecyclerView.NO_POSITION) {
                    (bindingAdapter as UserListAdapter).onOpenIllust(view, illust, items)
                }
            }

        init {
            binding.root.setOnClickListener { view ->
                if (bindingAdapterPosition != RecyclerView.NO_POSITION) {
                    preview?.let { (bindingAdapter as UserListAdapter).onOpenUser(view, it.user) }
                }
            }
            binding.recyclerviewUsershow.apply {
                adapter = thumbnails
                layoutManager =
                    LinearLayoutManager(context, LinearLayoutManager.HORIZONTAL, false).apply {
                        recycleChildrenOnDetach = true
                    }
                setRecycledViewPool(thumbnailsPool)
                setHasFixedSize(true)
                isNestedScrollingEnabled = false
            }
        }

        fun bind(row: UserPreviewRow) {
            val item = row.preview
            val previousUser = preview?.user
            preview = item
            bindFollow(row.followed)

            val changedUser = previousUser?.id != item.user.id
            val strip = binding.recyclerviewUsershow
            strip.visibility = if (item.illusts.isEmpty()) View.GONE else View.VISIBLE
            if (changedUser) {
                strip.stopScroll()
                thumbnails.submitList(null)
            }
            thumbnails.submitList(item.illusts.toList())
            if (changedUser) strip.scrollToPosition(0)
            binding.textviewUsershowname.text = "${item.user.name} : ${item.user.account}"
            Glide
                .with(binding.imageviewUsershow.context)
                .load(item.user.profile_image_urls.medium)
                .circleCrop()
                .transition(withCrossFade())
                .into(binding.imageviewUsershow)
        }

        fun bindFollow(followed: Boolean) {
            val context = binding.root.context
            binding.imageviewUsershow.strokeColor =
                ColorStateList.valueOf(
                    if (followed) context.workHighlightColor() else ThemeUtil.getColorPrimary(context),
                )
        }

        fun recycle() {
            preview = null
            thumbnails.submitList(null)
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding = ViewUserListItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding, thumbnailsPool)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
        payloads: List<Any>,
    ) {
        if (FollowChanged in payloads) {
            holder.bindFollow(getItem(position).followed)
        } else {
            onBindViewHolder(holder, position)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        super.onViewRecycled(holder)
        holder.recycle()
    }
}
