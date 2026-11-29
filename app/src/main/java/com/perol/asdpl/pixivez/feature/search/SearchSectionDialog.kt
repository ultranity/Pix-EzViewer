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

import android.view.View
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModelProvider
import com.google.android.material.datepicker.CalendarConstraints
import com.google.android.material.datepicker.DateValidatorPointBackward
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.tabs.TabLayout
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseDialogFragment
import com.perol.asdpl.pixivez.databinding.DialogSearchSectionBinding
import java.util.Calendar
import java.util.TimeZone

class SearchSectionDialog : BaseDialogFragment<DialogSearchSectionBinding>() {
    override fun onCreateDialogBinding(builder: MaterialAlertDialogBuilder) {
        val word = requireNotNull(requireArguments().getString("word"))
        val viewModel =
            ViewModelProvider(requireActivity(), SearchResultViewModel.factory(word))[SearchResultViewModel::class.java]
        var searchTargeti = viewModel.searchTarget
        binding.tablayoutSearchTarget.apply {
            clearOnTabSelectedListeners()
            searchTargeti.let { getTabAt(it)?.select() }
            addOnTabSelectedListener(
                object : TabLayout.OnTabSelectedListener {
                    override fun onTabReselected(tab: TabLayout.Tab?) {
                    }

                    override fun onTabUnselected(tab: TabLayout.Tab?) {
                    }

                    override fun onTabSelected(tab: TabLayout.Tab) {
                        searchTargeti = tab.position
                    }
                },
            )
        }
        var sorti = viewModel.sort
        binding.tablayoutSort.apply {
            clearOnTabSelectedListeners()
            sorti.let { getTabAt(it)?.select() }
            addOnTabSelectedListener(
                object : TabLayout.OnTabSelectedListener {
                    override fun onTabReselected(tab: TabLayout.Tab?) {}

                    override fun onTabUnselected(tab: TabLayout.Tab?) {}

                    override fun onTabSelected(tab: TabLayout.Tab) {
                        sorti = tab.position
                    }
                },
            )
        }

        binding.toggle.apply {
            setOnCheckedChangeListener { _, isChecked ->
                binding.pickDateLayout.visibility = if (isChecked) View.VISIBLE else View.GONE
            }
            isChecked = viewModel.endDate.value != null && viewModel.startDate.value != null
        }
        binding.pickButton.apply {
            viewModel.startDate.value?.let { text = it.generateDateString() }
            setOnClickListener {
                showDatePicker(R.string.start_date, viewModel.startDate.value) { date ->
                    text = date.generateDateString()
                    viewModel.startDate.value = date
                }
            }
        }
        binding.pickEndButton.apply {
            viewModel.endDate.value?.let { text = it.generateDateString() }
            setOnClickListener {
                showDatePicker(R.string.end_date, viewModel.endDate.value) { date ->
                    text = date.generateDateString()
                    viewModel.endDate.value = date
                }
            }
        }

        builder
            .setTitle(R.string.search_by)
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                viewModel.sort = sorti
                viewModel.searchTarget = searchTargeti
                viewModel.search(word)
            }
    }

    private fun showDatePicker(
        @StringRes title: Int,
        selected: Calendar?,
        onDateSelected: (Calendar) -> Unit,
    ) {
        val constraints =
            CalendarConstraints
                .Builder()
                .setValidator(DateValidatorPointBackward.now())
                .build()
        val picker =
            MaterialDatePicker.Builder
                .datePicker()
                .setTitleText(title)
                .setCalendarConstraints(constraints)
                .setSelection(selected?.utcDateSelection() ?: MaterialDatePicker.todayInUtcMilliseconds())
                .build()
        picker.addOnPositiveButtonClickListener { millis ->
            onDateSelected(Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis })
        }
        picker.show(childFragmentManager, "search_date")
    }
}

internal fun Calendar.utcDateSelection(): Long =
    Calendar
        .getInstance(TimeZone.getTimeZone("UTC"))
        .apply {
            clear()
            set(
                this@utcDateSelection.get(Calendar.YEAR),
                this@utcDateSelection.get(Calendar.MONTH),
                this@utcDateSelection.get(Calendar.DAY_OF_MONTH),
            )
        }.timeInMillis
