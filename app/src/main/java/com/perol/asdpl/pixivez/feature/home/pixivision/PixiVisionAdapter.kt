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

import android.view.ViewGroup
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.data.model.SpotlightArticlesBean
import com.perol.asdpl.pixivez.databinding.ViewPixivisionItemBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil

/**
 * Pixivision article cards for the home carousel and the article list.
 *
 * [columns] is the column count the cards are laid out in; it sets the thumbnail request size.
 * [viewed] holds the article URLs opened in this session, shared by both screens.
 */
class PixiVisionAdapter(
    private val columns: () -> Int,
    private val viewed: MutableSet<String>,
    private val onArticleClick: (SpotlightArticlesBean) -> Unit,
) : ListAdapter<SpotlightArticlesBean, PixiVisionAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(inflatePixivisionCard(parent))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
        payloads: List<Any>,
    ) {
        if (Viewed in payloads) {
            holder.showViewed(getItem(position))
        } else {
            onBindViewHolder(holder, position)
        }
    }

    override fun onViewRecycled(holder: Holder) {
        holder.recycle()
        super.onViewRecycled(holder)
    }

    /** Repaints the viewed markers after articles were opened from the other screen. */
    fun refreshViewed() = notifyItemRangeChanged(0, itemCount, Viewed)

    inner class Holder(
        private val card: ViewPixivisionItemBinding,
    ) : RecyclerView.ViewHolder(card.root) {
        private var article: SpotlightArticlesBean? = null
        private val primaryColor = MaterialColors.getColor(card.root, androidx.appcompat.R.attr.colorPrimary)
        private val viewedColor = MaterialColors.getColor(card.root, com.google.android.material.R.attr.colorSecondary)

        init {
            card.root.setOnClickListener {
                val item = article ?: return@setOnClickListener
                val url = item.article_url ?: return@setOnClickListener
                if (viewed.add(url)) showViewed(item)
                onArticleClick(item)
            }
        }

        fun bind(item: SpotlightArticlesBean) {
            article = item
            card.textViewPixivisionTitle.text = item.title
            showViewed(item)
            val image = card.imageViewPixivision
            Glide
                .with(image)
                .pixivisionThumbnail(image.context, item.thumbnail, columns())
                .placeholder(ThemeUtil.HALF_TRANS.toDrawable())
                .transition(withCrossFade())
                .into(image)
        }

        fun showViewed(item: SpotlightArticlesBean) {
            card.pixivisionViewed.setBackgroundColor(if (item.article_url in viewed) viewedColor else primaryColor)
        }

        fun recycle() {
            article = null
            // The application manager: recycling can run while the activity is being destroyed.
            Glide.with(card.root.context.applicationContext).clear(card.imageViewPixivision)
        }
    }

    private object Viewed

    private object Diff : DiffUtil.ItemCallback<SpotlightArticlesBean>() {
        override fun areItemsTheSame(
            oldItem: SpotlightArticlesBean,
            newItem: SpotlightArticlesBean,
        ) = oldItem.id == newItem.id && oldItem.article_url == newItem.article_url

        override fun areContentsTheSame(
            oldItem: SpotlightArticlesBean,
            newItem: SpotlightArticlesBean,
        ) = oldItem.title == newItem.title && oldItem.thumbnail == newItem.thumbnail
    }
}
