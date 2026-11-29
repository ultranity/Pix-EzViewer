package com.perol.asdpl.pixivez.feature.novel

import android.annotation.SuppressLint
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.perol.asdpl.pixivez.data.model.Novel
import com.perol.asdpl.pixivez.databinding.ViewNovelItemBinding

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
            Glide
                .with(binding.novelCover)
                .load(item.image_urls.medium)
                .transition(withCrossFade())
                .into(binding.novelCover)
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
