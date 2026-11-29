/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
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
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */
package com.perol.asdpl.pixivez.feature.illust

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseDialogFragment
import com.perol.asdpl.pixivez.data.model.BookmarkDetailBean
import com.perol.asdpl.pixivez.data.model.TagsBean
import com.perol.asdpl.pixivez.databinding.DialogBookmarkBinding
import kotlinx.coroutines.launch

class TagsBookMarkDialog : BaseDialogFragment<DialogBookmarkBinding>() {
    override fun onCreateDialogBinding(builder: MaterialAlertDialogBuilder) {
        val viewModel = ViewModelProvider(requireParentFragment())[PictureXViewModel::class.java]
        var tags =
            viewModel.illustDetail.value
                ?.tags
                .orEmpty()
                .map { TagsBean(it.name, false) }
        val edited = mutableMapOf<String, Boolean>()
        val list = binding.recyclerview
        val tagsAdapter =
            TagsAdapter { name, checked ->
                edited[name] = checked
                tags = tags.map { if (it.name == name) it.copy(is_registered = checked) else it }
                (list.adapter as TagsAdapter).submitList(tags)
            }
        list.apply {
            layoutManager = LinearLayoutManager(activity)
            adapter = tagsAdapter
        }
        tagsAdapter.submitList(tags)

        binding.add.setOnClickListener {
            val name =
                binding.editText.text
                    .toString()
                    .trim()
            if (name.isNotEmpty()) {
                edited[name] = true
                tags = listOf(TagsBean(name, true)) + tags.filterNot { it.name == name }
                tagsAdapter.submitList(tags) { if (list.isAttachedToWindow) list.scrollToPosition(0) }
                binding.editText.text?.clear()
            }
        }

        var rendered: BookmarkDetailBean? = null
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.tags.collect { detail ->
                    if (detail != null && detail !== rendered) {
                        rendered = detail
                        val serverNames = detail.tags.mapTo(HashSet()) { it.name }
                        val added = tags.filter { it.name in edited && it.name !in serverNames }
                        tags = added +
                            detail.tags.distinctBy { it.name }.map { tag ->
                                edited[tag.name]?.let { tag.copy(is_registered = it) } ?: tag
                            }
                        tagsAdapter.submitList(tags)
                    }
                }
            }
        }
        viewModel.onLoadTags()

        builder
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewModel.onDialogClick(false, tags.filter { it.is_registered }.map { it.name })
            }.setNeutralButton(R.string.bookmark_private) { _, _ ->
                viewModel.onDialogClick(true, tags.filter { it.is_registered }.map { it.name })
            }
    }

    companion object {
        const val TAG: String = "BookmarkTags"
    }
}
