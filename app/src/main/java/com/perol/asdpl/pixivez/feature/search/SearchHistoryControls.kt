package com.perol.asdpl.pixivez.feature.search

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.dao.SearchHistoryDao
import com.perol.asdpl.pixivez.databinding.ActivitySearchBinding
import com.perol.asdpl.pixivez.databinding.DialogSearchHistoryBinding
import com.perol.asdpl.pixivez.databinding.ViewSearchHistoryChipBinding
import com.perol.asdpl.pixivez.databinding.ViewSearchRowBinding
import kotlinx.coroutines.launch
import com.google.android.material.R as MaterialR

internal class SearchHistoryControls(
    private val activity: SearchActivity,
    private val binding: ActivitySearchBinding,
    private val dao: SearchHistoryDao,
    private val search: (String) -> Unit,
    private val hideKeyboard: () -> Unit,
) {
    private var words = emptyList<String>()
    private var dialog: BottomSheetDialog? = null
    private var sheet: DialogSearchHistoryBinding? = null
    private var undo: Snackbar? = null
    private val chips = binding.historyChips
    private val adapter =
        HistoryAdapter(
            select = {
                dismiss()
                search(it)
            },
            delete = ::delete,
        )

    val isOpen: Boolean
        get() = dialog?.isShowing == true

    init {
        binding.searchContent.addOnLayoutChangeListener { _, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) renderChips()
        }
    }

    fun update(history: List<String>) {
        words = history
        renderChips()
        if (isOpen) {
            if (words.isEmpty()) dismiss() else refreshSheet()
        }
    }

    fun open() {
        if (words.isEmpty() || isOpen) return
        hideKeyboard()
        val historyDialog = BottomSheetDialog(activity)
        val content = DialogSearchHistoryBinding.inflate(historyDialog.layoutInflater)
        dialog = historyDialog
        sheet = content
        content.historyList.layoutManager = LinearLayoutManager(historyDialog.context)
        content.historyList.adapter = adapter
        content.clearHistory.setOnClickListener {
            it.isEnabled = false
            activity.lifecycleScope.launch {
                val snapshot = dao.clearWithSnapshot()
                dismiss()
                if (snapshot.isEmpty()) return@launch
                undo?.dismiss()
                undo =
                    Snackbar
                        .make(binding.root, R.string.search_history_cleared, Snackbar.LENGTH_LONG)
                        .setAnchorView(binding.searchBar)
                        .setAction(R.string.search_undo) {
                            activity.lifecycleScope.launch { dao.restore(snapshot) }
                        }.also { it.show() }
            }
        }
        refreshSheet()
        historyDialog.setContentView(content.root)
        historyDialog.behavior.maxHeight =
            (activity.resources.displayMetrics.heightPixels * 0.74f).toInt()
        historyDialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        historyDialog.setOnDismissListener {
            content.historyList.adapter = null
            if (dialog === historyDialog) {
                dialog = null
                sheet = null
            }
        }
        historyDialog.show()
    }

    fun dismiss() {
        dialog?.dismiss()
    }

    private fun refreshSheet() {
        sheet?.historyTitle?.text = activity.getString(R.string.search_recent_count, words.size)
        adapter.submitList(words)
    }

    private fun delete(word: String) {
        activity.lifecycleScope.launch { dao.delete(word) }
    }

    private fun renderChips() {
        binding.historySection.isVisible = words.isNotEmpty()
        chips.removeAllViews()
        val width = binding.searchContent.width
        if (words.isEmpty() || width <= 0) return
        val gap = chips.chipSpacingHorizontal
        val candidates = mutableListOf<Chip>()
        var row = 1
        var used = 0
        var firstRowSize = 0
        for (word in words) {
            val chip = createHistoryChip(word, width)
            val nextWidth = chip.measuredWidth + if (used == 0) 0 else gap
            if (used + nextWidth > width) {
                if (row == 2) break
                row = 2
                firstRowSize = candidates.size
                used = 0
            }
            used += chip.measuredWidth + if (used == 0) 0 else gap
            candidates.add(chip)
        }
        if (candidates.size < words.size) {
            val all = createChip(activity.getString(R.string.search_history_all, words.size), width)
            all.chipBackgroundColor = color(all, MaterialR.attr.colorSecondaryContainer)
            all.chipStrokeWidth = 0f
            all.setTextColor(color(all, MaterialR.attr.colorOnSecondaryContainer))
            all.setOnClickListener { open() }
            while (candidates.size > firstRowSize && used + gap + all.measuredWidth > width) {
                used -= candidates.removeAt(candidates.lastIndex).measuredWidth + gap
            }
            candidates.add(all)
        }
        candidates.forEach(chips::addView)
    }

    private fun createChip(
        label: String,
        width: Int,
    ): Chip =
        ViewSearchHistoryChipBinding.inflate(activity.layoutInflater, chips, false).root.apply {
            text = label
            maxWidth = width
            measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST), View.MeasureSpec.UNSPECIFIED)
        }

    private fun createHistoryChip(
        word: String,
        width: Int,
    ): Chip =
        createChip(word, width).apply {
            // Keep the chip in its measured row when a long press reveals the delete icon.
            layoutParams.width = measuredWidth
            setOnClickListener { search(word) }
            setCloseIconResource(R.drawable.ic_close_black_24dp)
            closeIconTint = color(this, MaterialR.attr.colorOnSurfaceVariant)
            closeIconContentDescription = activity.getString(R.string.search_delete_history_entry, word)
            setOnCloseIconClickListener { delete(word) }
            setOnLongClickListener {
                isCloseIconVisible = !isCloseIconVisible
                true
            }
        }

    private fun color(
        view: View,
        attribute: Int,
    ): ColorStateList = ColorStateList.valueOf(MaterialColors.getColor(view, attribute))

    private class HistoryAdapter(
        private val select: (String) -> Unit,
        private val delete: (String) -> Unit,
    ) : ListAdapter<String, HistoryAdapter.Holder>(Diff) {
        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): Holder = Holder(ViewSearchRowBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(
            holder: Holder,
            position: Int,
        ) {
            val word = getItem(position)
            with(holder.binding) {
                rowBadge.setCardBackgroundColor(Color.TRANSPARENT)
                rowIcon.setImageResource(R.drawable.ic_search_history)
                rowTitle.text = word
                root.setOnClickListener { select(word) }
                rowAction.isVisible = true
                rowAction.setIconResource(R.drawable.ic_close_black_24dp)
                rowAction.contentDescription = root.context.getString(R.string.search_delete_history_entry, word)
                rowAction.setOnClickListener { delete(word) }
            }
        }

        class Holder(
            val binding: ViewSearchRowBinding,
        ) : RecyclerView.ViewHolder(binding.root)

        private object Diff : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(
                oldItem: String,
                newItem: String,
            ): Boolean = oldItem == newItem

            override fun areContentsTheSame(
                oldItem: String,
                newItem: String,
            ): Boolean = oldItem == newItem
        }
    }
}
