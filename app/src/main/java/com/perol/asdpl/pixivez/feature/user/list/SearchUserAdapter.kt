package com.perol.asdpl.pixivez.feature.user.list

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.ViewUsershowItemBinding
import com.google.android.material.R as MaterialR

internal class SearchUserAdapter(
    private val onOpenUser: (View, User) -> Unit,
    private val onOpenIllust: (View, Illust, List<Illust>) -> Unit,
    private val onToggleFollow: (User) -> Unit,
) : ListAdapter<UserPreviewRow, SearchUserAdapter.Holder>(UserListAdapter.DIFF) {
    init {
        stateRestorationPolicy = StateRestorationPolicy.PREVENT_WHEN_EMPTY
    }

    inner class Holder(
        private val binding: ViewUsershowItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        private val thumbnails = listOf(binding.preview1, binding.preview2, binding.preview3)

        init {
            binding.root.setOnClickListener { view ->
                val index = bindingAdapterPosition
                if (index != RecyclerView.NO_POSITION) onOpenUser(view, getItem(index).preview.user)
            }
            binding.userFollow.setOnClickListener {
                val index = bindingAdapterPosition
                if (index != RecyclerView.NO_POSITION) onToggleFollow(getItem(index).preview.user)
            }
        }

        fun bind(row: UserPreviewRow) {
            val user = row.preview.user
            binding.userName.text = user.name
            binding.userAccount.apply {
                isVisible = user.account.isNotEmpty()
                text = context.getString(R.string.search_user_handle, user.account)
            }
            Glide.with(binding.root).load(user.profile_image_urls.medium).into(binding.userAvatar)
            bindFollow(row)

            val works = row.preview.illusts.take(thumbnails.size)
            binding.userPreviews.isVisible = works.isNotEmpty()
            thumbnails.forEachIndexed { index, image ->
                val work = works.getOrNull(index)
                image.visibility = if (work == null) View.INVISIBLE else View.VISIBLE
                image.contentDescription = work?.title
                if (work == null) {
                    Glide.with(image).clear(image)
                    image.setOnClickListener(null)
                } else {
                    Glide.with(image).load(work.meta.first().square_medium).into(image)
                    image.setOnClickListener {
                        if (bindingAdapterPosition != RecyclerView.NO_POSITION) onOpenIllust(it, work, works)
                    }
                }
            }
        }

        fun bindFollow(row: UserPreviewRow) {
            binding.userFollow.apply {
                isVisible = !AppDataRepo.isSelfPage(row.preview.user.id)
                isEnabled = !row.followPending
                setText(if (row.followed) R.string.following else R.string.follow)
                isSelected = row.followed
                backgroundTintList =
                    ColorStateList.valueOf(
                        MaterialColors.getColor(
                            this,
                            if (row.followed) MaterialR.attr.colorSecondaryContainer else androidx.appcompat.R.attr.colorPrimary,
                        ),
                    )
                setTextColor(
                    MaterialColors.getColor(
                        this,
                        if (row.followed) MaterialR.attr.colorOnSecondaryContainer else MaterialR.attr.colorOnPrimary,
                    ),
                )
            }
        }
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ViewUsershowItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
        payloads: List<Any>,
    ) {
        if (payloads.contains(UserListAdapter.Companion.FollowChanged)) {
            holder.bindFollow(getItem(position))
        } else {
            holder.bind(getItem(position))
        }
    }
}
