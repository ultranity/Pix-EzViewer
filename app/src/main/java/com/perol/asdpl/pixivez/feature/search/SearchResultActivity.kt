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

import android.content.Intent
import android.os.Bundle
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.widget.PopupMenu
import androidx.core.app.ActivityOptionsCompat
import androidx.core.os.BundleCompat
import androidx.core.util.Pair
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.datepicker.MaterialDatePicker
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.databinding.ActivitySearchResultBinding
import com.perol.asdpl.pixivez.feature.home.mainChromeVisibility
import com.perol.asdpl.pixivez.feature.illust.springForce
import com.perol.asdpl.pixivez.ui.common.smartScrollToTop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Formatter
import com.google.android.material.R as MaterialR

class SearchResultActivity : RinkActivity() {
    override val sharedElementTargetId = R.id.search_bar

    private lateinit var binding: ActivitySearchResultBinding
    private lateinit var filters: SearchFilters
    private val novel get() = intent.getBooleanExtra(SearchRouter.NOVEL, false)
    private val premium get() = (AppDataRepo.accountState.value as? AccountState.Ready)?.user?.ispro == true
    private val word = MutableStateFlow("")
    internal val query = word.asStateFlow()
    private lateinit var requests: MutableStateFlow<SearchRequest>
    internal val workRequests get() = requests.asStateFlow()
    internal val workRequest get() = requests.value
    internal val searchBar get() = binding.searchBar

    private var chromeVisible = true
    internal var chromeProgress = 0f
        private set
    private val chromeMotion by lazy {
        SpringAnimation(FloatValueHolder()).apply {
            spring = springForce(MaterialR.attr.motionSpringDefaultEffects)
            setMinValue(0f)
            setMaxValue(1f)
            setMinimumVisibleChange(0.002f)
            addUpdateListener { _, progress, _ ->
                chromeProgress = progress
                positionChrome()
            }
        }
    }
    private val activeLists = mutableMapOf<Int, RecyclerView>()
    private val editor =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) {
                val edited = requireNotNull(result.data?.getStringExtra(SearchRouter.KEYWORD))
                if (edited != word.value) {
                    word.value = edited
                    binding.searchQuery.text = edited
                    showChrome(true)
                    reloadWorks()
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        word.value = requireNotNull(savedInstanceState?.getString(SearchRouter.KEYWORD) ?: intent.getStringExtra(SearchRouter.KEYWORD))
        filters = savedInstanceState?.let { BundleCompat.getSerializable(it, FILTERS, SearchFilters::class.java) } ?: SearchFilters()
        requests = MutableStateFlow(filters.request(word.value, premium))
        super.onCreate(savedInstanceState)

        binding = ActivitySearchResultBinding.inflate(layoutInflater)
        setContentView(binding.root)
        paintStatusBar(MaterialColors.getColor(binding.root, android.R.attr.colorBackground))
        binding.resultsPager.adapter = SearchResultAdapter(this, novel)
        binding.resultsPager.currentItem =
            savedInstanceState?.getInt(SearchRouter.INITIAL_TAB) ?: intent.getIntExtra(SearchRouter.INITIAL_TAB, 0)
        TabLayoutMediator(binding.resultTabs, binding.resultsPager) { tab, index ->
            tab.setText(
                when {
                    index == 1 -> R.string.search_result_users
                    novel -> R.string.novel
                    else -> R.string.illust
                },
            )
        }.attach()
        binding.resultTabs.addOnTabSelectedListener(
            object : TabLayout.OnTabSelectedListener {
                override fun onTabSelected(tab: TabLayout.Tab) = Unit

                override fun onTabUnselected(tab: TabLayout.Tab) = Unit

                override fun onTabReselected(tab: TabLayout.Tab) {
                    activeLists[tab.position]?.smartScrollToTop()
                    showChrome(true)
                }
            },
        )
        binding.resultsPager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    renderTab(position)
                    showChrome(true)
                }
            },
        )
        binding.resultHeader.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionChrome() }
        binding.searchBar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> positionChrome() }
        binding.searchBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }
        binding.searchQuery.text = word.value
        binding.searchQuery.setOnClickListener { editQuery(word.value) }
        binding.searchTrailing.setOnClickListener { editQuery("") }
        configureFilters()
        renderTab(binding.resultsPager.currentItem)
        @Suppress("UNCHECKED_CAST")
        val restoredPicker = supportFragmentManager.findFragmentByTag(DATE_PICKER) as? MaterialDatePicker<Pair<Long, Long>>
        restoredPicker?.let(::listenForDates)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SearchRouter.KEYWORD, word.value)
        outState.putInt(SearchRouter.INITIAL_TAB, binding.resultsPager.currentItem)
        outState.putSerializable(FILTERS, filters)
    }

    override fun onDestroy() {
        chromeMotion.cancel()
        super.onDestroy()
    }

    private fun editQuery(word: String) {
        val intent =
            Intent(this, SearchActivity::class.java)
                .putExtra(SearchActivity.EDIT_QUERY, true)
                .putExtra(SearchRouter.KEYWORD, word)
                .putExtra(SearchRouter.NOVEL, novel)
        val options =
            if (systemAnimationsEnabled()) {
                ActivityOptionsCompat.makeSceneTransitionAnimation(this, searchBar, SearchRouter.SEARCH_BAR)
            } else {
                null
            }
        editor.launch(intent, options)
    }

    private fun renderTab(position: Int) {
        binding.filterRow.isVisible = position == WORKS
        binding.bookmarkCount.isVisible = position == WORKS
    }

    private fun reloadWorks() {
        requests.value = filters.request(word.value, premium)
    }

    private fun applyFilters(updated: SearchFilters) {
        filters = updated
        renderFilters()
        reloadWorks()
    }

    private val sortLabels
        get() =
            listOf(
                R.string.search_sort_newest,
                R.string.search_sort_oldest,
                if (premium) R.string.search_sort_popular else R.string.search_sort_preview,
            )
    private val matchLabels =
        mapOf(
            SearchMatch.PartialTag to R.string.search_match_partial,
            SearchMatch.ExactTag to R.string.search_match_exact,
            SearchMatch.TitleAndCaption to R.string.search_match_caption,
            SearchMatch.Text to R.string.search_match_text,
            SearchMatch.Keyword to R.string.search_match_keyword,
        )
    private val periodLabels =
        listOf(
            R.string.search_period_any,
            R.string.search_period_day,
            R.string.search_period_week,
            R.string.search_period_month,
            R.string.search_period_half_year,
            R.string.search_period_year,
            R.string.search_period_custom,
        )

    private fun configureFilters() {
        val matches =
            listOf(SearchMatch.PartialTag, SearchMatch.ExactTag) +
                if (novel) listOf(SearchMatch.Text, SearchMatch.Keyword) else listOf(SearchMatch.TitleAndCaption)
        binding.localFilterChip.isVisible = !novel
        binding.sortChip.setOnClickListener {
            showChoices(binding.sortChip, sortLabels.map(::getString), filters.sort.ordinal) {
                applyFilters(filters.copy(sort = SearchSort.entries[it]))
            }
        }
        binding.matchChip.setOnClickListener {
            showChoices(binding.matchChip, matches.map { getString(matchLabels.getValue(it)) }, matches.indexOf(filters.match)) {
                applyFilters(filters.copy(match = matches[it]))
            }
        }
        binding.timeChip.setOnClickListener {
            showChoices(binding.timeChip, periodLabels.map(::getString), filters.period.ordinal) {
                val period = SearchPeriod.entries[it]
                if (period == SearchPeriod.Custom) showDatePicker() else applyFilters(filters.copy(period = period, customRange = null))
            }
        }
        binding.bookmarkCount.setOnClickListener {
            val options = listOf(getString(R.string.search_bookmark_off)) + BOOKMARK_COUNTS.map(::bookmarkLabel)
            showChoices(binding.bookmarkCount, options, BOOKMARK_COUNTS.indexOf(filters.bookmarkCount) + 1) {
                applyFilters(filters.copy(bookmarkCount = BOOKMARK_COUNTS.getOrNull(it - 1)))
            }
        }
        binding.resetFilters.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            applyFilters(SearchFilters())
            binding.filterRow.scrollTo(0, 0)
        }
        renderFilters()
    }

    private fun bookmarkLabel(count: Int) = getString(R.string.search_bookmark_threshold, count)

    private fun renderFilters() {
        binding.sortChip.render(getString(sortLabels[filters.sort.ordinal]), filters.sort != SearchSort.Newest)
        binding.matchChip.render(getString(matchLabels.getValue(filters.match)), filters.match != SearchMatch.PartialTag)
        val range = filters.customRange
        val timeLabel =
            if (range == null) {
                getString(periodLabels[filters.period.ordinal])
            } else {
                Formatter().use {
                    DateUtils.formatDateRange(this, it, range.start, range.end, DateUtils.FORMAT_SHOW_DATE, "UTC")
                    it.toString()
                }
            }
        binding.timeChip.render(timeLabel, filters.period != SearchPeriod.Any)
        binding.bookmarkCount.render(
            filters.bookmarkCount?.let(::bookmarkLabel) ?: getString(R.string.search_bookmarks),
            filters.bookmarkCount != null,
        )
        binding.bookmarkCount.contentDescription =
            getString(R.string.search_bookmark_filter_description, binding.bookmarkCount.text)
        binding.resetFilters.isVisible = filters.isActive
    }

    private fun Chip.render(
        label: CharSequence,
        active: Boolean,
    ) {
        text = label
        isChecked = active
    }

    private fun showChoices(
        anchor: Chip,
        options: List<String>,
        checked: Int,
        select: (Int) -> Unit,
    ) {
        anchor.isChecked = checked != 0
        PopupMenu(this, anchor).apply {
            options.forEachIndexed { index, label -> menu.add(0, index, index, label) }
            menu.setGroupCheckable(0, true, true)
            menu[checked].isChecked = true
            setOnMenuItemClickListener {
                anchor.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                select(it.itemId)
                true
            }
            show()
        }
    }

    private fun showDatePicker() {
        val picker =
            MaterialDatePicker.Builder
                .dateRangePicker()
                .apply { filters.customRange?.let { setSelection(Pair(it.start, it.end)) } }
                .setTitleText(R.string.search_period_custom)
                .build()
        listenForDates(picker)
        picker.show(supportFragmentManager, DATE_PICKER)
    }

    private fun listenForDates(picker: MaterialDatePicker<Pair<Long, Long>>) {
        picker.addOnPositiveButtonClickListener { dates ->
            applyFilters(
                filters.copy(
                    period = SearchPeriod.Custom,
                    customRange = SearchDateRange(requireNotNull(dates.first), requireNotNull(dates.second)),
                ),
            )
        }
    }

    internal fun bindLocalFilter(
        open: () -> Unit,
        toggleAutoLoad: () -> Boolean,
    ) {
        binding.localFilterChip.setOnClickListener {
            it as Chip
            it.isChecked = it.tag == true
            open()
        }
        binding.localFilterChip.setOnLongClickListener { toggleAutoLoad() }
    }

    internal fun renderLocalFilter(
        visible: Int,
        loaded: Int,
    ) {
        binding.localFilterChip.tag = visible < loaded
        binding.localFilterChip.render(getString(R.string.search_filter_count, visible, loaded), visible < loaded)
        binding.localFilterChip.contentDescription = getString(R.string.filter_settings_count, visible, loaded)
    }

    internal fun bindList(
        position: Int,
        list: RecyclerView,
        swipeRefresh: SwipeRefreshLayout,
        owner: LifecycleOwner,
        bottomInset: (Int) -> Unit = { list.updatePadding(bottom = it) },
    ) {
        activeLists[position] = list
        val topPadding = list.paddingTop
        val bottomPadding = list.paddingBottom
        val clipToPadding = list.clipToPadding
        val refreshStart = swipeRefresh.progressViewStartOffset
        val refreshEnd = swipeRefresh.progressViewEndOffset
        list.clipToPadding = false

        fun updateInsets() {
            val top = binding.resultTabs.height + if (position == WORKS) binding.filterRow.height else 0
            list.updatePadding(top = topPadding + top)
            if (swipeRefresh.progressViewStartOffset != refreshStart + top) {
                swipeRefresh.setProgressViewOffset(false, refreshStart + top, refreshEnd + top)
            }
            bottomInset(searchBar.height + (searchBar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin)
        }
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateInsets() }
        val listener =
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    if (binding.resultsPager.currentItem != position ||
                        !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    ) {
                        return
                    }
                    mainChromeVisibility(dy, list.canScrollVertically(-1))?.let(::showChrome)
                }
            }
        binding.resultHeader.addOnLayoutChangeListener(layoutListener)
        searchBar.addOnLayoutChangeListener(layoutListener)
        list.addOnScrollListener(listener)
        owner.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    if (activeLists[position] === list) activeLists.remove(position)
                    list.removeOnScrollListener(listener)
                    list.updatePadding(top = topPadding, bottom = bottomPadding)
                    list.clipToPadding = clipToPadding
                    swipeRefresh.setProgressViewOffset(false, refreshStart, refreshEnd)
                    binding.resultHeader.removeOnLayoutChangeListener(layoutListener)
                    searchBar.removeOnLayoutChangeListener(layoutListener)
                }
            },
        )
        updateInsets()
    }

    private fun showChrome(visible: Boolean) {
        if (chromeVisible == visible) return
        chromeVisible = visible
        val accessibility = if (visible) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        binding.resultHeader.importantForAccessibility = accessibility
        searchBar.importantForAccessibility = accessibility
        val target = if (visible) 0f else 1f
        if (systemAnimationsEnabled()) {
            chromeMotion.animateToFinalPosition(target)
        } else {
            chromeMotion.cancel()
            chromeProgress = target
            positionChrome()
        }
    }

    private fun positionChrome() {
        binding.resultHeader.translationY = -binding.resultHeader.height * chromeProgress
        val margin = (searchBar.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
        searchBar.translationY = (searchBar.height + margin) * chromeProgress
    }

    companion object {
        internal const val WORKS = 0
        internal const val USERS = 1
        private const val FILTERS = "search_filters"
        private const val DATE_PICKER = "search_dates"
        private val BOOKMARK_COUNTS = listOf(100, 250, 500, 1000, 5000, 10000, 20000, 30000, 50000)
    }
}
