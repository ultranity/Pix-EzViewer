package com.perol.asdpl.pixivez.core

import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import androidx.recyclerview.widget.SimpleItemAnimator
import com.afollestad.dragselectrecyclerview.DragSelectReceiver
import com.afollestad.dragselectrecyclerview.DragSelectTouchListener
import com.afollestad.dragselectrecyclerview.Mode
import com.bumptech.glide.Glide
import com.chad.brvah.viewholder.BaseViewHolder
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.withDownloadRoot
import com.perol.asdpl.pixivez.base.KotlinUtil.all
import com.perol.asdpl.pixivez.base.UtilFunc.rotate
import com.perol.asdpl.pixivez.base.UtilFunc.setMargins
import com.perol.asdpl.pixivez.core.paging.PagerState
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.objects.InteractionUtil
import com.perol.asdpl.pixivez.objects.ToastQ
import com.perol.asdpl.pixivez.objects.dp
import com.perol.asdpl.pixivez.services.Works


class DownPicListAdapter : PicListXAdapter(R.layout.view_ranking_item_s) {
    override fun setAction(CollectMode: Int) = Unit

    override fun convert(holder: BaseViewHolder, item: WorkRow) {
        super.convert(holder, item)
        holder.getView<MaterialCardView>(R.id.cardview).isChecked = item.selected
    }
}

class SelectDownloadFragment : PicListFragment() {
    override val initialSource = ListSource.Collect

    override fun createAdapter(): PicListAdapter = DownPicListAdapter()

    // DragSelectTouchListener receives RecyclerView positions, including the header.
    private fun workIdAt(position: Int) =
        listAdapter.data.getOrNull(position - listAdapter.headerLayoutCount)?.illust?.id?.toLong()

    private val receiver = object : DragSelectReceiver {
        override fun isSelected(index: Int) = workIdAt(index) in viewModel.selectedIds.value

        override fun isIndexSelectable(index: Int) = workIdAt(index) != null

        override fun getItemCount() = listAdapter.itemCount

        override fun setSelected(index: Int, selected: Boolean) {
            workIdAt(index)?.let { viewModel.setSelected(it, selected) }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding.swipeRefreshLayout.isEnabled = false
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, clearSelectionOnBack)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.selectedIds.collect { clearSelectionOnBack.isEnabled = it.isNotEmpty() }
            }
        }

        val touchListener = DragSelectTouchListener.create(requireContext(), receiver) {
            mode = Mode.RANGE
        }
        listAdapter.setOnItemClickListener { _, itemView, position ->
            if (viewModel.selectedIds.value.isNotEmpty()) {
                val adapterPosition = position + listAdapter.headerLayoutCount
                receiver.setSelected(adapterPosition, !receiver.isSelected(adapterPosition))
            } else {
                listAdapter.onOpenWork?.invoke(itemView, listAdapter.data[position].illust)
            }
        }
        listAdapter.setOnItemLongClickListener { _, _, position ->
            touchListener.setIsActive(true, position + listAdapter.headerLayoutCount)
        }
        binding.recyclerview.addOnItemTouchListener(touchListener)
        (binding.recyclerview.itemAnimator as? SimpleItemAnimator)?.apply {
            changeDuration = 0
            supportsChangeAnimations = false
        }
    }

    override fun configSourceControls() {
        binding.fab.apply {
            visibility = View.VISIBLE
            setImageResource(R.drawable.ic_action_download)
            setOnClickListener {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.download)
                    .setMessage(selectedHintStr(true))
                    .setPositiveButton(R.string.ok) { _, _ ->
                        downloadAllSelected()
                    }.show()
            }
            setOnLongClickListener {
                ToastQ.post(getString(R.string.download) + selectedHintStr())
                rotate()
                downloadAllSelected()
                true
            }
        }
        FloatingActionButton(requireContext()).apply {
            binding.coordinatorlayout.addView(this)
            Glide.with(context).load(R.drawable.ic_love_mono).into(this)
            setOnClickListener {
                val status = viewModel.selectedWorks().map { it.is_bookmarked }.all()
                if (status == null) {
                    MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.bookmark)
                        .setMessage(selectedHintStr(true))
                        .setPositiveButton(R.string.all) { _, _ ->
                            bookmarkAllSelected(true)
                        }.setNegativeButton(R.string.flip) { _, _ ->
                            bookmarkAllSelected(null)
                        }.setNeutralButton(R.string.dislike) { _, _ ->
                            bookmarkAllSelected(false)
                        }.show()
                } else {
                    val target = status.not()
                    setLike(context, target)
                    ToastQ.post(
                        getString(if (target) R.string.bookmarked else R.string.dislike) +
                                selectedHintStr()
                    )
                    bookmarkAllSelected(target)
                    rotate()
                }
            }
            setOnLongClickListener {
                bookmarkAllSelected(true)
                rotate()
                true
            }
            setMargins(binding.fab) {
                it.marginEnd = 2 * it.marginEnd + 60.dp
            }
        }
        headerBinding.imgBtnConfig.setOnClickListener { viewModel.toggleAutoLoad() }
        headerBinding.imgBtnR.setIconResource(R.drawable.ic_action_rank)
        headerBinding.imgBtnR.setOnClickListener {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.action_select)
                .setPositiveButton(R.string.all) { _, _ ->
                    viewModel.selectAll()
                }
                .setNegativeButton(R.string.all_cancel) { _, _ ->
                    viewModel.cancelVisibleSelection()
                }
                .setNeutralButton(R.string.select_reverse) { _, _ ->
                    viewModel.invertSelection()
                }
                .show()
        }

    }

    private val clearSelectionOnBack = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            viewModel.clearSelection()
        }
    }

    override fun updateHeader(page: PagerState<Illust>, rows: List<WorkRow>) {
        headerBinding.imgBtnConfig.setText(
            if (viewModel.canAutoLoad) R.string.loading
            else com.chad.brvah.R.string.brvah_load_complete
        )
        headerBinding.imgBtnR.text = selectedHintStr()
    }

    private fun bookmarkAllSelected(target: Boolean?) {
        viewModel.selectedWorks().forEach { item ->
            if (target ?: !item.is_bookmarked) InteractionUtil.like(item) { viewModel.refreshVisibility() }
            else InteractionUtil.unlike(item) { viewModel.refreshVisibility() }
        }
    }

    private fun downloadAllSelected() {
        val selected = viewModel.selectedWorks()
        if (selected.isNotEmpty()) requireContext().withDownloadRoot { Works.downloadAll(selected) }
    }

    private fun selectedHintStr(debug: Boolean = false): String {
        val total = viewModel.pageState.value.items.size
        val selected = viewModel.selectedWorks().size
        val count = "$selected/$total"
        if (!debug) return count
        val skipped = viewModel.selectedIds.value.size - selected
        return "$count($skipped skipped)"
    }
}
