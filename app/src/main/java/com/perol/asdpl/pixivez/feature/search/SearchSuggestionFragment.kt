package com.perol.asdpl.pixivez.feature.search

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.databinding.FragmentSearchSuggestionsBinding
import com.perol.asdpl.pixivez.databinding.TagstextItemBinding
import kotlinx.coroutines.launch

/**
 * A placeholder fragment containing a simple view.
 */
class SearchSuggestionFragment : Fragment() {
    private lateinit var binding: FragmentSearchSuggestionsBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentSearchSuggestionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    private class TagsTextAdapter(
        private val onClick: (Tag) -> Unit,
    ) : ListAdapter<Tag, TagsTextAdapter.Holder>(
            object : DiffUtil.ItemCallback<Tag>() {
                override fun areItemsTheSame(
                    oldItem: Tag,
                    newItem: Tag,
                ) = oldItem.name == newItem.name

                override fun areContentsTheSame(
                    oldItem: Tag,
                    newItem: Tag,
                ) = oldItem == newItem
            },
        ) {
        override fun onCreateViewHolder(
            parent: ViewGroup,
            viewType: Int,
        ): Holder {
            val binding = TagstextItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
            return Holder(binding, onClick)
        }

        override fun onBindViewHolder(
            holder: Holder,
            position: Int,
        ) = holder.bind(getItem(position))

        class Holder(
            private val binding: TagstextItemBinding,
            onClick: (Tag) -> Unit,
        ) : RecyclerView.ViewHolder(binding.root) {
            private var tag: Tag? = null

            init {
                binding.root.setOnClickListener { tag?.let(onClick) }
            }

            fun bind(item: Tag) {
                tag = item
                binding.name.text = item.name
                binding.translatedName.text = item.translated_name
            }
        }
    }

    private val searchSuggestionViewModel: SearchSuggestionViewModel by viewModels({ requireActivity() })
    private lateinit var tagsTextAdapter: TagsTextAdapter

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        tagsTextAdapter =
            TagsTextAdapter { tag ->
                searchSuggestionViewModel.addHistory(tag)
                SearchRouter.startWordSearch(requireActivity(), tag.name)
            }
        binding.recyclerview.layoutManager = LinearLayoutManager(activity)
        binding.recyclerview.adapter = tagsTextAdapter
        binding.advices.visibility = View.GONE
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                searchSuggestionViewModel.autoCompleteTags.collect {
                    binding.advices.visibility = if (it.isNotEmpty()) View.VISIBLE else View.GONE
                    tagsTextAdapter.submitList(it)
                }
            }
        }
    }
}
