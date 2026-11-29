package com.perol.asdpl.pixivez.feature.user

import android.os.Bundle
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.perol.asdpl.pixivez.base.BaseDialogFragment
import com.perol.asdpl.pixivez.data.InteractionUtil.visRestrictTag
import com.perol.asdpl.pixivez.databinding.ViewTagsShowBinding
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

// UserBookMarkFragment
class TagsShowDialog : BaseDialogFragment<ViewTagsShowBinding>() {
    companion object {
        const val RESULT_KEY = "bookmark_tag_result"
        const val RESULT_TAG = "tag"
        const val RESULT_RESTRICT = "restrict"

        fun newInstance(
            uid: Int,
            index: Int = 0,
        ) = TagsShowDialog().apply {
            this.uid = uid
            this.index = index
        }
    }

    private var uid: Int by argument()
    private var index: Int by argument()
    val viewModel: BookMarkTagViewModel by viewModels()

    override fun onCreateDialogBinding(builder: MaterialAlertDialogBuilder) {
        val initialRestrict = visRestrictTag(index != 0)
        val initialized = viewModel.setup(uid, initialRestrict)
        val selectedIndex =
            if (initialized) {
                index
            } else {
                if (viewModel.selectedRestrict.value == "public") 0 else 1
            }
        if (initialized) viewModel.refresh(initialRestrict)

        val tagsShowAdapter =
            TagsShowAdapter { tag ->
                sendTagResult(
                    tag.name,
                    visRestrictTag(binding.tablayout.selectedTabPosition != 0),
                )
            }
        val footerAdapter = PagerFooterAdapter { viewModel.loadMore() }
        binding.recyclerviewTags.adapter = ConcatAdapter(tagsShowAdapter, footerAdapter)
        binding.recyclerviewTags.layoutManager = GridLayoutManager(context, 1)
        val scheduleLoad =
            binding.recyclerviewTags.loadMoreNearEnd(
                canLoad = {
                    viewModel.state.value.loadState == LoadState.Idle &&
                        viewModel.state.value.nextUrl != null &&
                        viewModel.isSelectable(viewModel.selectedRestrict.value)
                },
                loadMore = viewModel::loadMore,
            )

        binding.all.setOnClickListener {
            sendTagResult(
                "",
                visRestrictTag(binding.tablayout.selectedTabPosition != 0),
            )
        }

        binding.tablayout.selectTab(binding.tablayout.getTabAt(selectedIndex))
        binding.tablayout.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabReselected(tab: TabLayout.Tab?) = Unit

                override fun onTabUnselected(tab: TabLayout.Tab?) = Unit

                override fun onTabSelected(tab: TabLayout.Tab?) {
                    if (tab != null) {
                        viewModel.refresh(visRestrictTag(tab.position != 0))
                    }
                }
            },
        )

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    viewModel.selectedRestrict,
                    viewModel.loadedRestrict,
                    viewModel.state,
                ) { selectedRestrict, loadedRestrict, state ->
                    Triple(selectedRestrict, loadedRestrict, state)
                }.collect { (selectedRestrict, loadedRestrict, state) ->
                    val visibleTags =
                        if (selectedRestrict == loadedRestrict) {
                            state.items
                        } else {
                            emptyList()
                        }
                    tagsShowAdapter.submitList(visibleTags) {
                        footerAdapter.render(
                            state,
                            hasItems = visibleTags.isNotEmpty() || state.loadState is LoadState.Error,
                        )
                        scheduleLoad()
                    }
                }
            }
        }
    }

    private fun sendTagResult(
        tag: String,
        restrict: String,
    ) {
        if (tag.isNotEmpty() && !viewModel.isSelectable(restrict)) return
        parentFragmentManager.setFragmentResult(
            RESULT_KEY,
            Bundle().apply {
                putString(RESULT_TAG, tag)
                putString(RESULT_RESTRICT, restrict)
            },
        )
        dismiss()
    }
}
