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
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.databinding.ViewImgmanagerItemBinding

class ImgManagerAdapter(
    private val onClick: (ImgManagerRow, Int) -> Unit,
) : ListAdapter<ImgManagerRow, ImgManagerAdapter.Holder>(DIFF) {
    class Holder(
        val binding: ViewImgmanagerItemBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: ImgManagerRow? = null
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(ViewImgmanagerItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)).also { holder ->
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
        binding.root.contentDescription = item.name.takeUnless { item.isDirectory }
        val surface = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorSurfaceContainerLow)
        binding.itemImg.background = surface.toDrawable()
        binding.itemImg.scaleType =
            if (item.isDirectory) {
                android.widget.ImageView.ScaleType.CENTER_INSIDE
            } else {
                android.widget.ImageView.ScaleType.CENTER_CROP
            }
        // Thumbnails read through the storage provider; the background folder scan holds off meanwhile.
        if (!item.isDirectory) Storage.noteForeground()
        Glide
            .with(binding.itemImg.context)
            .load(if (item.isDirectory) R.drawable.ic_folder_downloads else item.uri)
            .placeholder(surface.toDrawable())
            .into(binding.itemImg)
        binding.itemName.text = item.name.takeIf { item.isDirectory }
        binding.itemName.visibility = if (item.isDirectory) View.VISIBLE else View.GONE
        binding.itemPart.text = item.part.takeIf { it.isNotEmpty() }?.let { "p$it" }
        binding.itemPart.visibility = if (!item.isDirectory && item.part.isNotEmpty()) View.VISIBLE else View.GONE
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
                ) = oldItem.document == newItem.document

                // The same document reached through another tree URI shows the same picture, so it is not rebound.
                override fun areContentsTheSame(
                    oldItem: ImgManagerRow,
                    newItem: ImgManagerRow,
                ) = oldItem.copy(uri = newItem.uri) == newItem
            }
    }
}

class RenameReviewAdapter(
    private val onCheckedChanged: (RenameReviewRow, Boolean) -> Unit,
) : ListAdapter<RenameReviewRow, RenameReviewAdapter.Holder>(DIFF) {
    class Holder(
        val binding: com.perol.asdpl.pixivez.databinding.ItemRenameReviewBinding,
    ) : RecyclerView.ViewHolder(binding.root) {
        var item: RenameReviewRow? = null
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ) = Holder(
        com.perol.asdpl.pixivez.databinding.ItemRenameReviewBinding
            .inflate(LayoutInflater.from(parent.context), parent, false),
    ).also { holder ->
        holder.binding.root.setOnClickListener {
            if (holder.item?.newName != holder.item?.oldName) holder.binding.reviewCheck.performClick()
        }
        holder.binding.reviewCheck.setOnClickListener {
            holder.item?.let { onCheckedChanged(it, holder.binding.reviewCheck.isChecked) }
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.item = item
        val thumbnail = holder.binding.reviewThumbnail
        val placeholder = MaterialColors.getColor(thumbnail, com.google.android.material.R.attr.colorSurfaceContainerHigh).toDrawable()
        Glide
            .with(thumbnail)
            .load(item.uri)
            .placeholder(placeholder)
            .centerCrop()
            .into(thumbnail)
        holder.binding.oldName.text = item.oldName
        holder.binding.newName.text = item.newName
        holder.binding.reviewMeta.text =
            listOfNotNull("#${item.pid}", item.part.takeIf(String::isNotEmpty)?.let { "p$it" }, item.size, item.time).joinToString(" · ")
        holder.binding.reviewCheck.isChecked = item.checked
        holder.binding.reviewCheck.isEnabled = item.newName != item.oldName
        holder.binding.reviewCheck.visibility = if (item.newName == item.oldName) View.GONE else View.VISIBLE
        holder.binding.newName.visibility = if (item.newName == item.oldName) View.GONE else View.VISIBLE
        holder.binding.oldName.paint.isStrikeThruText = item.newName != item.oldName
    }

    override fun onViewRecycled(holder: Holder) {
        holder.item = null
        val thumbnail = holder.binding.reviewThumbnail
        Glide.with(thumbnail.context.applicationContext).clear(thumbnail)
        super.onViewRecycled(holder)
    }

    companion object {
        private val DIFF =
            object : DiffUtil.ItemCallback<RenameReviewRow>() {
                override fun areItemsTheSame(
                    oldItem: RenameReviewRow,
                    newItem: RenameReviewRow,
                ) = oldItem.uri == newItem.uri

                override fun areContentsTheSame(
                    oldItem: RenameReviewRow,
                    newItem: RenameReviewRow,
                ) = oldItem == newItem
            }
    }
}
