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

import android.text.Html
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.model.CommentsBean
import com.perol.asdpl.pixivez.databinding.ViewCommentItemBinding
import com.perol.asdpl.pixivez.ui.common.EmojiUtil
import com.perol.asdpl.pixivez.ui.common.GlideAssetsImageGetter

class CommentAdapter(
    private val onCommentClick: (CommentsBean) -> Unit,
    private val onUserClick: (CommentsBean, android.view.View) -> Unit,
    private val onReplyClick: ((CommentsBean) -> Unit)? = null,
) : ListAdapter<CommentsBean, CommentAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder =
        Holder(
            ViewCommentItemBinding.inflate(LayoutInflater.from(parent.context), parent, false),
            onCommentClick,
            onUserClick,
            onReplyClick,
        )

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    class Holder(
        private val binding: ViewCommentItemBinding,
        onCommentClick: (CommentsBean) -> Unit,
        onUserClick: (CommentsBean, android.view.View) -> Unit,
        onReplyClick: ((CommentsBean) -> Unit)?,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var item: CommentsBean? = null

        init {
            binding.root.setOnClickListener { item?.let(onCommentClick) }
            binding.commentuserimage.setOnClickListener { view -> item?.let { onUserClick(it, view) } }
            binding.replyToHit.isVisible = onReplyClick != null
            if (onReplyClick != null) binding.replyToHit.setOnClickListener { item?.let(onReplyClick) }
        }

        fun bind(comment: CommentsBean) {
            item = comment
            binding.commentDate.text = comment.date
            binding.commentUsername.text = comment.user.name
            val text = EmojiUtil.transform(comment.comment)
            binding.commentDetail.text =
                if (text.hashCode() == comment.comment.hashCode()) {
                    comment.comment
                } else {
                    Html.fromHtml(text, GlideAssetsImageGetter(binding.commentDetail, "Emoji"), null)
                }
            val stamp = comment.stamp
            binding.commentStamp.isVisible = stamp != null
            val glide = Glide.with(binding.root)
            if (stamp != null) {
                glide.load(stamp.stamp_url).into(binding.commentStamp)
            } else {
                glide.clear(binding.commentStamp)
            }
            val avatar = comment.user.profile_image_urls.medium
            if (!avatar.isNullOrEmpty() && avatar != "https://source.pixiv.net/common/images/no_profile.png") {
                Glide
                    .with(binding.root)
                    .load(avatar)
                    .placeholder(R.mipmap.ic_noimage_foreground)
                    .circleCrop()
                    .into(binding.commentuserimage)
            } else {
                Glide.with(binding.root).load(R.mipmap.ic_noimage_round).into(binding.commentuserimage)
            }
        }
    }

    private object Diff : DiffUtil.ItemCallback<CommentsBean>() {
        override fun areItemsTheSame(
            oldItem: CommentsBean,
            newItem: CommentsBean,
        ) = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: CommentsBean,
            newItem: CommentsBean,
        ) = oldItem == newItem
    }
}
