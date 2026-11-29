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

package com.perol.asdpl.pixivez.feature.search

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityOptions
import android.os.Bundle
import android.util.Pair
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.size
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.chip.Chip
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentSearchTrendBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.getMaxColumn
import kotlinx.coroutines.launch

class TrendTagFragment : Fragment() {
    private val viewModel: TrendTagViewModel by viewModels()
    private lateinit var binding: FragmentSearchTrendBinding
    private var foldedChipIndex: Int = 15

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentSearchTrendBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        // binding.recyclerview.isNestedScrollingEnabled = false
        binding.recyclerview.layoutManager =
            StaggeredGridLayoutManager(
                getMaxColumn(50 + requireContext().resources.configuration.orientation * 100),
                StaggeredGridLayoutManager.VERTICAL,
            )
        lateinit var trendTagAdapter: TrendingTagAdapter
        trendTagAdapter =
            TrendingTagAdapter(
                onClick = { tag ->
                    upToPage(tag.tag)
                    viewModel.addHistory(tag.tag)
                },
                onLongClick = { _, position, view ->
                    val options =
                        if (appSettings.animation) {
                            val mainimage = view.findViewById<ImageView>(R.id.imageview_trendingtag)
                            ActivityOptions
                                .makeSceneTransitionAnimation(
                                    context as Activity,
                                    Pair(mainimage, "mainimage"),
                                ).toBundle()
                        } else {
                            null
                        }
                    PictureActivity.start(
                        requireContext(),
                        trendTagAdapter.currentList.map { it.illust.id }.toIntArray(),
                        position,
                        squareThumbHint = true,
                        options = options,
                    )
                },
            )
        binding.recyclerview.adapter = trendTagAdapter
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.trendTags.collect {
                        if (it != null) trendTagAdapter.submitList(it)
                    }
                }
                launch {
                    viewModel.searchHistory.collect {
                        binding.chipgroup.removeAllViews()
                        it.take(foldedChipIndex).forEach { word ->
                            binding.chipgroup.addView(getChip(word))
                        }
                        if (it.size > foldedChipIndex) binding.chipgroup.addView(getExpandChip())
                        if (it.isNotEmpty()) binding.chipgroup.addView(getClearChip())
                    }
                }
            }
        }
        viewModel.getIllustTrendTags()
    }

    private fun getChip(word: String): Chip {
        val chip = Chip(requireContext())
        chip.text = word
        chip.setOnClickListener {
            upToPage(word)
        }
        chip.setOnLongClickListener {
            chip.visibility = View.GONE
            viewModel.deleteHistory(word)
            true
        }
        return chip
    }

    private fun getClearChip(): Chip {
        val chip = Chip(requireContext())
        chip.setChipIconResource(R.drawable.ic_action_del)
        chip.setChipIconTintResource(ThemeUtil.getTextColorPrimaryResID(requireContext()))
        chip.setText(R.string.clearhistory)
        chip.setOnClickListener {
            MaterialDialogs(requireContext()).show {
                setTitle(R.string.clearhistory)
                confirmButton { _, _ ->
                    viewModel.clearHistory()
                    binding.chipgroup.removeAllViews()
                }
                cancelButton()
            }
        }
        return chip
    }

    @SuppressLint("SetTextI18n")
    private fun getExpandChip(): Chip {
        val chip = Chip(requireContext())
        chip.text = "more"
        chip.setChipIconResource(R.drawable.ic_menu_more)
        chip.setChipIconTintResource(ThemeUtil.getTextColorPrimaryResID(requireContext()))
        chip.iconEndPadding = 0F
        chip.setOnClickListener {
            binding.chipgroup.removeViewAt(foldedChipIndex)
            viewModel.searchHistory.value.drop(foldedChipIndex).forEachIndexed { index, s ->
                val chip = getChip(s)
                binding.chipgroup.addView(chip, index + foldedChipIndex)
            }
            binding.chipgroup.addView(getFoldChip(), viewModel.searchHistory.value.size)
        }
        return chip
    }

    private fun getFoldChip(): Chip {
        val chip = Chip(requireContext())
        chip.setChipIconResource(R.drawable.ic_action_fold)
        chip.setChipIconTintResource(ThemeUtil.getTextColorPrimaryResID(requireContext()))
        chip.setOnClickListener {
            (foldedChipIndex.until(binding.chipgroup.size - 1)).forEach { _ ->
                binding.chipgroup.removeViewAt(foldedChipIndex)
            }
            binding.chipgroup.addView(getExpandChip(), foldedChipIndex)
        }
        return chip
    }

    private fun upToPage(query: String) {
        val nameQuery = query.split('|')[0]
        SearchRouter.startWordSearch(requireActivity(), nameQuery)
    }
}
