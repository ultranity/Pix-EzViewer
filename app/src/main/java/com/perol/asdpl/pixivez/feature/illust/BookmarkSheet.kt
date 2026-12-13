package com.perol.asdpl.pixivez.feature.illust

import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.ChipGroup
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.data.model.TagsBean
import com.perol.asdpl.pixivez.data.resolveBookmarkPrivacy
import com.perol.asdpl.pixivez.databinding.DialogBookmarkSheetBinding
import com.perol.asdpl.pixivez.databinding.ViewBookmarkTagBinding
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching

/**
 * Bookmarks one work with tags. The work's own tags show at once. Only pixiv's bookmark detail knows which tags an
 * existing bookmark has, its restrict and the user's other bookmark tags, so it is requested when the work is
 * bookmarked, or when the user opens their own tags.
 */
class BookmarkSheet : BottomSheetDialogFragment() {
    private var workId: Int by argument()
    private var _binding: DialogBookmarkSheetBinding? = null
    private val binding get() = requireNotNull(_binding)
    private lateinit var work: Illust
    private lateinit var tags: BookmarkSheetTags
    private var privateBookmark = false

    /** Whether saving keeps the bookmark's tags: false only while an existing bookmark's detail is unknown. */
    private var ready = false
    private var loadingDetails = false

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
        work = IllustCacheRepo.get(workId) ?: run {
            dismiss()
            return
        }
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        val draftTags = savedInstanceState?.getStringArrayList(DRAFT_TAGS)
        if (draftTags != null) {
            val selected = savedInstanceState.getStringArrayList(DRAFT_SELECTED_TAGS).orEmpty().toSet()
            tags = BookmarkSheetTags(draftTags, selected, null)
            privateBookmark = savedInstanceState.getBoolean(DRAFT_PRIVATE)
            ready = true
        } else {
            tags = BookmarkSheetTags(work.tags.map { it.name }.distinct(), emptySet(), null)
            privateBookmark = resolveBookmarkPrivacy(work.isR18, appSettings.privateAdultBookmarks, null)
            ready = !work.is_bookmarked
        }
        binding.tagInputLayout.setEndIconOnClickListener { addTagFromInput() }
        binding.tagInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                addTagFromInput()
                true
            } else {
                false
            }
        }
        binding.selectAll.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            tags = tags.toggleAll()
            renderTags()
        }
        binding.ownTagsToggle.setOnClickListener {
            if (tags.ownTags == null) {
                loadDetails()
            } else {
                binding.ownTags.isVisible = !binding.ownTags.isVisible
            }
        }
        listOf(binding.publicFilled, binding.publicTonal).forEach { button ->
            button.setOnClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                saveBookmark(private = false)
            }
        }
        listOf(binding.privateFilled, binding.privateTonal).forEach { button ->
            button.setOnClickListener { view ->
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                saveBookmark(private = true)
            }
        }
        binding.remove.isVisible = work.is_bookmarked
        binding.remove.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            WorkActions.bookmark(work, ActionSource.Detail, target = false)
            dismiss()
        }
        binding.retry.setOnClickListener { loadDetails() }
        renderTags()
        renderActions()
        if (!ready) loadDetails()
    }

    private fun loadDetails() {
        if (loadingDetails) return
        loadingDetails = true
        binding.errorRow.isVisible = false
        binding.ownTagsToggle.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launchCatching(
            { WorkActions.bookmarkDetails(workId) },
            { detail ->
                loadingDetails = false
                val applyRegistered = !ready
                if (applyRegistered) {
                    privateBookmark = detail.restrict == "private"
                    binding.remove.isVisible = detail.is_bookmarked
                    ready = true
                } else {
                    // The user opened "My tags"; a bookmarked work's own load keeps them folded away.
                    binding.ownTags.isVisible = true
                }
                tags = tags.withDetail(detail.tags, applyRegistered)
                renderTags()
                renderActions()
            },
            {
                loadingDetails = false
                binding.errorRow.isVisible = true
                renderTags()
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
        binding.tagInput.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        tags = tags.add(name)
        binding.tagInput.text?.clear()
        renderTags()
    }

    private fun renderTags() {
        renderChips(binding.tags, tags.tags)
        val ownTags = tags.ownTags
        renderChips(binding.ownTags, ownTags.orEmpty())
        binding.ownTagsToggle.isVisible = ownTags == null || ownTags.isNotEmpty()
        binding.ownTagsToggle.isEnabled = !loadingDetails
        binding.selectAll.isVisible = tags.tags.isNotEmpty()
        renderSelectAll()
    }

    private fun renderSelectAll() {
        binding.selectAll.setText(if (tags.allSelected) R.string.bookmark_sheet_clear else R.string.bookmark_sheet_select_all)
    }

    private fun renderChips(
        group: ChipGroup,
        names: List<String>,
    ) {
        group.removeAllViews()
        names.forEach { tag ->
            val chip = ViewBookmarkTagBinding.inflate(layoutInflater, group, false).root
            chip.text = tag
            chip.isChecked = tag in tags.selected
            chip.setOnCheckedChangeListener { _, checked ->
                tags = tags.select(tag, checked)
                renderSelectAll()
            }
            group.addView(chip)
        }
    }

    private fun renderActions() {
        binding.publicFilled.isVisible = !privateBookmark
        binding.publicTonal.isVisible = privateBookmark
        binding.privateFilled.isVisible = privateBookmark
        binding.privateTonal.isVisible = !privateBookmark
        listOf(binding.publicFilled, binding.publicTonal, binding.privateFilled, binding.privateTonal).forEach {
            it.isEnabled = ready
        }
    }

    private fun saveBookmark(private: Boolean) {
        WorkActions.bookmark(work, ActionSource.Detail, tags = tags.selected.toList(), `private` = private)
        dismiss()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (_binding != null && ready) {
            outState.putBoolean(DRAFT_PRIVATE, privateBookmark)
            outState.putStringArrayList(DRAFT_TAGS, ArrayList(tags.draftTags))
            outState.putStringArrayList(DRAFT_SELECTED_TAGS, ArrayList(tags.selected))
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

/** The bookmark sheet's tags and which of them the bookmark gets. */
internal data class BookmarkSheetTags(
    /** The work's tags, then tags of the bookmark the work lacks and tags the user typed. */
    val tags: List<String>,
    val selected: Set<String>,
    /** The user's other bookmark tags, or null until the bookmark detail is loaded. */
    val ownTags: List<String>?,
) {
    val allSelected get() = tags.isNotEmpty() && selected.containsAll(tags)

    /** The upper list of a restored sheet: picked tags among the user's own tags move up with the others. */
    val draftTags get() = tags + ownTags.orEmpty().filter { it in selected }

    /** "Select all" picks every tag of the upper list; once all are picked it clears them. */
    fun toggleAll() = copy(selected = if (allSelected) selected - tags.toSet() else selected + tags)

    fun select(
        tag: String,
        checked: Boolean,
    ) = copy(selected = if (checked) selected + tag else selected - tag)

    /** A typed tag goes first in the upper list, picked. */
    fun add(tag: String) =
        BookmarkSheetTags(
            tags = if (tag in tags) tags else listOf(tag) + tags,
            selected = selected + tag,
            ownTags = ownTags?.minus(tag),
        )

    /**
     * Merges pixiv's bookmark detail, which lists the work's tags and then the user's other bookmark tags, each marked
     * when the bookmark has it. With [applyRegistered] (the work is bookmarked and the sheet did not know its tags yet)
     * the bookmark's tags are picked, and those the work lacks join the upper list.
     */
    fun withDetail(
        detail: List<TagsBean>,
        applyRegistered: Boolean,
    ): BookmarkSheetTags {
        val registered = if (applyRegistered) detail.filter { it.is_registered }.map { it.name } else emptyList()
        val shown = (tags + registered).distinct()
        return BookmarkSheetTags(shown, selected + registered, detail.map { it.name }.distinct().filter { it !in shown })
    }
}
