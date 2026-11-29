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

import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.core.graphics.drawable.toDrawable
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.google.android.material.color.MaterialColors
import com.google.android.material.motion.MotionUtils
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.model.SpotlightArticlesBean
import com.perol.asdpl.pixivez.databinding.ViewPixivisionItemBinding
import com.perol.asdpl.pixivez.databinding.ViewPixivisionItemSmallBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil

class PixiVisionAdapter(
    private val banner: Boolean = false,
    private val onArticleClick: (SpotlightArticlesBean) -> Unit,
) : ListAdapter<SpotlightArticlesBean, PixiVisionAdapter.Holder>(Diff) {
    private val viewed = mutableSetOf<String>()
    private var lastAnimatedPosition = RecyclerView.NO_POSITION

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val inflater = LayoutInflater.from(parent.context)
        return if (banner) {
            val binding = ViewPixivisionItemSmallBinding.inflate(inflater, parent, false)
            Holder(binding.root, binding.imageViewPixivision, binding.textViewPixivisionTitle, binding.pixivisionViewed)
        } else {
            val binding = ViewPixivisionItemBinding.inflate(inflater, parent, false)
            Holder(binding.root, binding.imageViewPixivision, binding.textViewPixivisionTitle, binding.pixivisionViewed)
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    override fun onViewAttachedToWindow(holder: Holder) {
        super.onViewAttachedToWindow(holder)
        val position = holder.bindingAdapterPosition
        if (holder.itemView.context.systemAnimationsEnabled() && position > lastAnimatedPosition) {
            lastAnimatedPosition = position
            holder.animateEntry()
        }
    }

    // A detached or recycled card must never keep a half-finished entry scale.
    override fun onViewDetachedFromWindow(holder: Holder) {
        holder.finishEntry()
        super.onViewDetachedFromWindow(holder)
    }

    override fun onViewRecycled(holder: Holder) {
        holder.finishEntry()
        holder.recycle()
        super.onViewRecycled(holder)
    }

    inner class Holder(
        root: View,
        private val image: ImageView,
        private val title: TextView,
        private val viewedIndicator: View,
    ) : RecyclerView.ViewHolder(root) {
        private var article: SpotlightArticlesBean? = null
        private val primaryColor = MaterialColors.getColor(root, androidx.appcompat.R.attr.colorPrimary)
        private val viewedColor = MaterialColors.getColor(root, com.google.android.material.R.attr.colorSecondary)

        // Owned by the holder: RecyclerView's item animator cancels View.animate(), which would
        // leave the card stuck at a partial scale.
        private val entry =
            ObjectAnimator
                .ofPropertyValuesHolder(
                    root,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 0.5f, 1f),
                    PropertyValuesHolder.ofFloat(View.SCALE_Y, 0.5f, 1f),
                ).apply {
                    duration =
                        MotionUtils
                            .resolveThemeDuration(
                                root.context,
                                com.google.android.material.R.attr.motionDurationMedium2,
                                300,
                            ).toLong()
                    interpolator =
                        MotionUtils.resolveThemeInterpolator(
                            root.context,
                            com.google.android.material.R.attr.motionEasingEmphasizedDecelerateInterpolator,
                            DecelerateInterpolator(),
                        )
                }

        fun animateEntry() = entry.start()

        fun finishEntry() {
            if (entry.isRunning) entry.end()
        }

        init {
            (if (banner) root else image).setOnClickListener {
                val item = article ?: return@setOnClickListener
                if (bindingAdapterPosition == RecyclerView.NO_POSITION) return@setOnClickListener
                val url = item.article_url ?: return@setOnClickListener
                if (banner && viewed.add(url)) {
                    notifyItemChanged(bindingAdapterPosition, Viewed)
                    showViewed(item)
                }
                onArticleClick(item)
            }
        }

        fun bind(item: SpotlightArticlesBean) {
            article = item
            title.text = item.title
            showViewed(item)
            Glide
                .with(image)
                .load(item.thumbnail)
                .diskCacheStrategy(DiskCacheStrategy.RESOURCE)
                .placeholder(ThemeUtil.HALF_TRANS.toDrawable())
                .transition(withCrossFade())
                .into(image)
        }

        fun showViewed(item: SpotlightArticlesBean) {
            viewedIndicator.setBackgroundColor(if (item.article_url in viewed) viewedColor else primaryColor)
        }

        fun recycle() {
            article = null
            Glide.with(image.context.applicationContext).clear(image)
        }
    }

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
