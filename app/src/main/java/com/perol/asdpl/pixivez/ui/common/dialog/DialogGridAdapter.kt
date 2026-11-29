package com.perol.asdpl.pixivez.ui.common.dialog

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.annotation.ColorInt
import androidx.annotation.DrawableRes
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.databinding.DialogGridItemBinding

internal data class DialogGridItem(
    val label: String,
    @DrawableRes val icon: Int = 0,
    @ColorInt val color: Int = Color.TRANSPARENT,
    @ColorInt val iconTint: Int? = null,
)

internal class DialogGridAdapter(
    items: List<DialogGridItem>,
    private val selectable: Boolean = false,
    initialSelectedPosition: Int = RecyclerView.NO_POSITION,
    private val onClick: (Int) -> Unit = {},
) : ListAdapter<DialogGridItem, DialogGridAdapter.Holder>(Diff) {
    var selectedPosition = initialSelectedPosition
        private set

    init {
        submitList(items)
    }

    class Holder(
        val binding: DialogGridItemBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder {
        val binding = DialogGridItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return Holder(binding).also { holder ->
            binding.root.setOnClickListener {
                val position = holder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return@setOnClickListener
                if (selectable && position != selectedPosition) {
                    val previous = selectedPosition
                    selectedPosition = position
                    if (previous != RecyclerView.NO_POSITION) notifyItemChanged(previous)
                    notifyItemChanged(position)
                }
                onClick(position)
            }
        }
    }

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = with(holder.binding) {
        val item = getItem(position)
        label.text = item.label
        icon.setImageResource(item.icon)
        icon.setBackgroundColor(item.color)
        icon.imageTintList = item.iconTint?.let(ColorStateList::valueOf)
        root.isChecked = position == selectedPosition
    }

    private object Diff : DiffUtil.ItemCallback<DialogGridItem>() {
        override fun areItemsTheSame(
            oldItem: DialogGridItem,
            newItem: DialogGridItem,
        ) = oldItem.label == newItem.label

        override fun areContentsTheSame(
            oldItem: DialogGridItem,
            newItem: DialogGridItem,
        ) = oldItem == newItem
    }
}

internal fun MaterialDialogs.setGrid(adapter: DialogGridAdapter) {
    setView(
        RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, 4)
            this.adapter = adapter
        },
    )
}
