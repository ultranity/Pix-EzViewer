package com.perol.asdpl.pixivez.feature.novel

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Novel
import com.perol.asdpl.pixivez.databinding.ViewNovelItemBinding
import com.perol.asdpl.pixivez.ui.common.view.PixelationTransformation
import com.perol.asdpl.pixivez.ui.common.view.ResizeTransformation

class NovelListAdapter : ListAdapter<Novel, NovelListAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding = ViewNovelItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding)
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        holder.bind(getItem(position))
    }

    class Holder(
        private val binding: ViewNovelItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        private var novel: Novel? = null

        init {
            binding.root.setOnClickListener {
                novel?.let { NovelActivity.start(binding.root.context, it.id) }
            }
        }

        @SuppressLint("SetTextI18n")
        fun bind(item: Novel) {
            novel = item
            binding.novelTitle.text = item.title
            binding.novelAuthor.text = item.user.name
            binding.novelMeta.text = "${item.text_length} · ♥ ${item.total_bookmarks}"
            val request =
                Glide
                    .with(binding.novelCover)
                    .load(item.image_urls.medium)
                    .transition(withCrossFade())
            // Same rule as illust cards: R-18 previews stay pixelated unless the user opts in.
            if (item.x_restrict > 0 && !appSettings.adultContent) {
                request
                    .placeholder(R.drawable.h)
                    .transform(ResizeTransformation(8), PixelationTransformation())
            }
            request.into(binding.novelCover)
        }
    }

    private object Diff : DiffUtil.ItemCallback<Novel>() {
        override fun areItemsTheSame(
            oldItem: Novel,
            newItem: Novel,
        ) = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: Novel,
            newItem: Novel,
        ) = oldItem == newItem
    }
}
