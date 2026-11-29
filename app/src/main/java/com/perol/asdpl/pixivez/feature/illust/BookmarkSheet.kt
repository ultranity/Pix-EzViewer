package com.perol.asdpl.pixivez.feature.illust

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.InteractionUtil
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.DialogBookmarkSheetBinding
import com.perol.asdpl.pixivez.databinding.ViewBookmarkTagBinding
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching

class BookmarkSheet : BottomSheetDialogFragment() {
    private var workId: Int by argument()
    private var _binding: DialogBookmarkSheetBinding? = null
    private val binding get() = requireNotNull(_binding)
    private val selectedTags = linkedSetOf<String>()
    private var availableTags = emptyList<String>()
    private var work: Illust? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = DialogBookmarkSheetBinding.inflate(inflater, container, false).also { _binding = it }.root

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val cachedWork = IllustCacheRepo.get(workId)
        if (cachedWork == null) {
            dismiss()
            return
        }
        work = cachedWork
        binding.save.isEnabled = false
        binding.remove.isEnabled = false
        binding.publicButton.isEnabled = false
        binding.privateButton.isEnabled = false
        binding.tagInput.isEnabled = false
        binding.addTag.isEnabled = false
        binding.publicButton.setOnClickListener { binding.publicButton.isChecked = true }
        binding.privateButton.setOnClickListener { binding.privateButton.isChecked = true }
        binding.addTag.setOnClickListener { addTagFromInput() }
        binding.tagInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addTagFromInput()
                true
            } else {
                false
            }
        }
        binding.save.setOnClickListener { saveBookmark() }
        binding.remove.setOnClickListener {
            InteractionUtil.unlike(cachedWork)
            dismiss()
        }
        binding.retry.setOnClickListener { loadDetails(savedInstanceState) }
        loadDetails(savedInstanceState)
    }

    private fun loadDetails(savedInstanceState: Bundle?) {
        binding.progress.isVisible = true
        binding.retry.isVisible = false
        binding.error.isVisible = false
        viewLifecycleOwner.lifecycleScope.launchCatching(
            {
                RetrofitRepository
                    .getInstance()
                    .api
                    .getIllustBookmarkDetail(workId)
                    .bookmark_detail
            },
            { detail ->
                val privateBookmark =
                    savedInstanceState?.getBoolean(DRAFT_PRIVATE, detail.restrict == "private")
                        ?: (detail.restrict == "private")
                binding.publicButton.isChecked = !privateBookmark
                binding.privateButton.isChecked = privateBookmark
                availableTags =
                    (savedInstanceState?.getStringArrayList(DRAFT_TAGS).orEmpty() + detail.tags.map { it.name }).distinct()
                selectedTags.clear()
                selectedTags.addAll(
                    savedInstanceState?.getStringArrayList(DRAFT_SELECTED_TAGS)
                        ?: detail.tags.filter { it.is_registered }.map { it.name },
                )
                renderTags()
                binding.save.setText(if (detail.is_bookmarked) R.string.bookmark_sheet_save else R.string.bookmark_sheet_add)
                binding.remove.isVisible = detail.is_bookmarked
                binding.save.isEnabled = true
                binding.remove.isEnabled = true
                binding.publicButton.isEnabled = true
                binding.privateButton.isEnabled = true
                binding.tagInput.isEnabled = true
                binding.addTag.isEnabled = true
                binding.progress.isVisible = false
            },
            {
                binding.progress.isVisible = false
                binding.retry.isVisible = true
                binding.error.isVisible = true
            },
            retryCount = 2,
        )
    }

    private fun addTagFromInput() {
        val name =
            binding.tagInput.text
                ?.toString()
                ?.trim()
                .orEmpty()
        if (name.isEmpty()) return
        selectedTags.add(name)
        if (name !in availableTags) availableTags = listOf(name) + availableTags
        binding.tagInput.text?.clear()
        renderTags()
    }

    private fun renderTags() {
        binding.tags.removeAllViews()
        availableTags.forEach { tag ->
            val chip = ViewBookmarkTagBinding.inflate(layoutInflater, binding.tags, false).root
            chip.text = tag
            chip.isChecked = tag in selectedTags
            chip.setOnCheckedChangeListener { _, checked ->
                if (checked) selectedTags.add(tag) else selectedTags.remove(tag)
            }
            binding.tags.addView(chip)
        }
    }

    private fun saveBookmark() {
        val currentWork = work ?: return
        WorkActions.bookmark(
            currentWork,
            tags = selectedTags.toList(),
            `private` = binding.privateButton.isChecked,
        )
        dismiss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (_binding?.save?.isEnabled == true) {
            outState.putBoolean(DRAFT_PRIVATE, binding.privateButton.isChecked)
            outState.putStringArrayList(DRAFT_TAGS, ArrayList(availableTags))
            outState.putStringArrayList(DRAFT_SELECTED_TAGS, ArrayList(selectedTags))
        }
        super.onSaveInstanceState(outState)
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private const val TAG = "BookmarkSheet"
        private const val DRAFT_PRIVATE = "draftPrivate"
        private const val DRAFT_TAGS = "draftTags"
        private const val DRAFT_SELECTED_TAGS = "draftSelectedTags"

        fun show(
            fragmentManager: FragmentManager,
            workId: Int,
        ) {
            if (fragmentManager.findFragmentByTag(TAG) == null && !fragmentManager.isStateSaved) {
                BookmarkSheet().apply { this.workId = workId }.show(fragmentManager, TAG)
            }
        }
    }
}
