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

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Rect
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.GridLayoutManager
import com.google.android.material.color.MaterialColors
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PixivLink
import com.perol.asdpl.pixivez.app.PixivTarget
import com.perol.asdpl.pixivez.app.open
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.ActivitySearchBinding
import com.perol.asdpl.pixivez.databinding.ViewSearchRowBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.launch
import kotlin.math.abs
import com.google.android.material.R as MaterialR

class SearchActivity : RinkActivity() {
    companion object {
        private const val KEYWORD = "keyword"
        private const val SEARCH_BAR = "search_bar"
        private const val HISTORY_OPEN = "history_open"

        fun start(
            context: Context,
            keyword: String,
        ) {
            context.startActivity(Intent(context, SearchActivity::class.java).putExtra(KEYWORD, keyword))
        }

        internal fun start(
            activity: Activity,
            source: View,
        ) {
            activity.startActivity(
                Intent(activity, SearchActivity::class.java),
                activity.sharedElementOptions(source, SEARCH_BAR),
            )
        }
    }

    override val sharedElementTargetId = R.id.search_bar

    private val viewModel: SearchViewModel by viewModels()
    private lateinit var binding: ActivitySearchBinding
    private lateinit var history: SearchHistoryControls
    private lateinit var trendAdapter: TrendingTagAdapter
    private lateinit var keyboard: WindowInsetsControllerCompat
    private var showKeyboardOnFocus = false
    private var alignContentToBottom = true
    private var swipeStart: Float? = null
    private val touchSlop by lazy { ViewConfiguration.get(this).scaledTouchSlop }
    private var input: SearchInput = SearchInput.Empty
    private var openedClipboard: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivitySearchBinding.inflate(layoutInflater)
        setContentView(binding.root)
        paintStatusBar(MaterialColors.getColor(binding.root, MaterialR.attr.colorSurface))
        keyboard = WindowInsetsControllerCompat(window, binding.searchInput)
        history = SearchHistoryControls(this, binding, viewModel.historyDao, ::searchHistory, ::hideKeyboard)
        configureTrends()
        configureInput()
        binding.searchBack.setOnClickListener { finishAfterTransition() }
        onBackPressedDispatcher.addCallback(this) { finishAfterTransition() }

        val alignContent =
            View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (alignContentToBottom) {
                    binding.searchScroll.scrollTo(0, binding.searchContent.height)
                }
            }
        binding.searchScroll.addOnLayoutChangeListener(alignContent)
        binding.searchContent.addOnLayoutChangeListener(alignContent)

        var restoreHistory = savedInstanceState?.getBoolean(HISTORY_OPEN) == true
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.history.collect { words ->
                        history.update(words)
                        if (restoreHistory && words.isNotEmpty()) {
                            restoreHistory = false
                            history.open()
                        }
                        if (input is SearchInput.Text) renderSuggestions()
                    }
                }
                launch { viewModel.suggestions.collect { if (input is SearchInput.Text) renderSuggestions() } }
                launch { viewModel.trends.collect(::renderTrends) }
            }
        }

        if (savedInstanceState == null) {
            val keyword = intent.getStringExtra(KEYWORD)
            if (keyword != null) {
                binding.searchInput.setText(keyword)
                search(keyword)
            } else {
                showKeyboardOnFocus = true
                binding.searchInput.requestFocus()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(HISTORY_OPEN, history.isOpen)
    }

    override fun onDestroy() {
        history.dismiss()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !::binding.isInitialized) return
        if (input == SearchInput.Empty) refreshClipboard()
        if (showKeyboardOnFocus) {
            showKeyboardOnFocus = false
            keyboard.show(WindowInsetsCompat.Type.ime())
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val bounds = Rect()
                binding.searchScroll.getGlobalVisibleRect(bounds)
                swipeStart = event.rawY.takeIf { bounds.contains(event.rawX.toInt(), it.toInt()) }
            }

            MotionEvent.ACTION_MOVE -> {
                val start = swipeStart
                if (start != null && abs(event.rawY - start) > touchSlop) {
                    swipeStart = null
                    alignContentToBottom = false
                    hideKeyboard()
                }
            }

            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> swipeStart = null
        }
        return super.dispatchTouchEvent(event)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?,
    ) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != SearchRouter.REQUEST_WORD) return
        if (resultCode == RESULT_OK) {
            data?.getStringExtra("word")?.let(::setInputText)
        } else if (intent.hasExtra(KEYWORD)) {
            finish()
        }
    }

    private fun configureInput() {
        binding.searchInput.doAfterTextChanged {
            val text = it?.toString().orEmpty()
            input = classifySearchInput(text)
            alignContentToBottom = true
            val idle = input == SearchInput.Empty
            binding.idleContent.isVisible = idle
            binding.suggestionRows.isVisible = !idle
            if (idle && hasWindowFocus()) refreshClipboard()
            val hasText = text.isNotEmpty()
            binding.searchTrailing.setIconResource(if (hasText) R.drawable.ic_close_black_24dp else R.drawable.ic_gallery)
            binding.searchTrailing.contentDescription =
                getString(if (hasText) R.string.search_clear_input else R.string.searchsource)
            viewModel.autocomplete(if (input is SearchInput.Text) lastSearchWord(text) else "")
            renderSuggestions()
            binding.searchScroll.requestLayout()
        }
        binding.searchInput.setOnEditorActionListener { _, action, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (action != EditorInfo.IME_ACTION_SEARCH && !enter) return@setOnEditorActionListener false
            if (event?.action == KeyEvent.ACTION_UP) return@setOnEditorActionListener true
            when (val current = input) {
                is SearchInput.Link -> openLink(current.target)
                is SearchInput.Text -> search(current.text)
                is SearchInput.Digits -> search(current.text)
                SearchInput.Empty -> Unit
            }
            true
        }
        binding.searchTrailing.setOnClickListener {
            if (binding.searchInput.text.isNullOrEmpty()) {
                hideKeyboard()
                startActivity(Intent(this, SaucenaoActivity::class.java))
            } else {
                setInputText("")
                binding.searchInput.requestFocus()
                keyboard.show(WindowInsetsCompat.Type.ime())
            }
        }
    }

    private fun configureTrends() {
        val columns = (resources.configuration.screenWidthDp / 120).coerceAtLeast(3)
        binding.trendTiles.layoutManager = GridLayoutManager(this, columns)
        trendAdapter =
            TrendingTagAdapter(
                onClick = { search(it.name) },
                onLongClick = { tag, position, tile ->
                    hideKeyboard()
                    if (tag.target is PixivTarget.Work) {
                        val image = tile.findViewById<ImageView>(R.id.imageview_trendingtag)
                        PictureActivity.start(
                            this,
                            trendAdapter.currentList.map { (it.target as PixivTarget.Work).id }.toIntArray(),
                            position,
                            squareThumbHint = true,
                            options = sharedElementOptions(image, "mainimage"),
                        )
                    } else {
                        tag.target.open(this)
                    }
                },
            )
        binding.trendTiles.adapter = trendAdapter
        binding.retryTrends.setOnClickListener { viewModel.loadTrends() }
    }

    private fun renderTrends(result: Result<List<TrendingTag>>?) {
        val tags = result?.getOrNull().orEmpty()
        val failed = result?.isFailure == true
        binding.retryTrends.isVisible = failed
        binding.trendTiles.isVisible = tags.isNotEmpty()
        binding.trendsSection.isVisible = tags.isNotEmpty() || failed
        trendAdapter.submitList(tags)
    }

    private fun refreshClipboard() {
        val item = detectSearchClipboard()
        val target = item?.takeUnless { it.text == openedClipboard }?.target
        binding.clipboardCard.isVisible = target != null
        if (item == null || target == null) return
        val title =
            when (target) {
                is PixivTarget.Work -> getString(R.string.search_clipboard_work, target.id)
                is PixivTarget.Artist -> getString(R.string.search_clipboard_artist, target.id)
                is PixivTarget.Novel -> getString(R.string.search_clipboard_novel, target.id)
                is PixivTarget.Profile -> target.url
            }
        binding.clipboardTarget.text = getString(R.string.search_clipboard_target, title)
        binding.clipboardCard.setOnClickListener {
            openedClipboard = item.text
            appSettings.lastClipboard = item.text
            binding.clipboardCard.isVisible = false
            openTarget(target)
        }
    }

    private fun renderSuggestions() {
        val rows = binding.suggestionRows
        rows.removeAllViews()
        when (val current = input) {
            SearchInput.Empty -> Unit
            is SearchInput.Digits -> {
                val id = current.text.toIntOrNull()?.takeIf { it > 0 }
                val novelMode = appSettings.novelMode
                addSuggestion(R.drawable.ic_search, getString(R.string.search_for_word, current.text)) {
                    search(current.text)
                }
                addTargetRow(
                    R.drawable.ic_action_user,
                    R.string.search_open_artist,
                    current.text,
                    id?.let(PixivTarget::Artist),
                )
                addTargetRow(
                    if (novelMode) R.drawable.ic_search_book else R.drawable.ic_gallery,
                    if (novelMode) R.string.search_open_novel else R.string.search_open_work,
                    current.text,
                    id?.let { if (novelMode) PixivTarget.Novel(it) else PixivTarget.Work(it) },
                )
            }

            is SearchInput.Link -> {
                val target = current.target
                when (target) {
                    PixivLink.InvalidId -> addTargetRow(R.drawable.ic_search_link, R.string.wrong_id, null, null, true)
                    is PixivTarget.Work ->
                        addTargetRow(
                            R.drawable.ic_gallery,
                            R.string.search_open_work,
                            target.id.toString(),
                            target,
                            true,
                        )
                    is PixivTarget.Artist ->
                        addTargetRow(
                            R.drawable.ic_action_user,
                            R.string.search_open_artist,
                            target.id.toString(),
                            target,
                            true,
                        )
                    is PixivTarget.Novel ->
                        addTargetRow(
                            R.drawable.ic_search_book,
                            R.string.search_open_novel,
                            target.id.toString(),
                            target,
                            true,
                        )
                    is PixivTarget.Profile -> addTargetRow(R.drawable.ic_search_link, R.string.search_open_profile, null, target, true)
                }
            }

            is SearchInput.Text -> {
                val text = binding.searchInput.text.toString()
                val tags = viewModel.suggestions.value
                if (tags?.isFailure == true) {
                    addSuggestion(R.drawable.ic_sync, getString(R.string.search_retry_tags)) {
                        viewModel.autocomplete(lastSearchWord(text))
                    }
                }
                tags?.getOrNull().orEmpty().asReversed().forEach { tag ->
                    val word = replaceLastSearchWord(text, tag.name)
                    addSuggestion(R.drawable.ic_action_tag, tag.name, tag.translated_name, fill = {
                        setInputText("$word ")
                        binding.searchInput.requestFocus()
                        keyboard.show(WindowInsetsCompat.Type.ime())
                    }) { search(word) }
                }
                viewModel.history.value
                    .asSequence()
                    .filter { it.contains(current.text, ignoreCase = true) }
                    .take(3)
                    .toList()
                    .asReversed()
                    .forEach { word ->
                        addSuggestion(R.drawable.ic_search_history, word) { searchHistory(word) }
                    }
            }
        }
        if (alignContentToBottom) {
            binding.searchScroll.scrollTo(0, binding.searchContent.height)
        }
    }

    private fun addTargetRow(
        @DrawableRes icon: Int,
        @StringRes title: Int,
        id: String?,
        target: PixivTarget?,
        fromLink: Boolean = false,
    ) {
        val row =
            addSuggestion(
                icon,
                if (id == null) getString(title) else getString(title, id),
                if (fromLink) getString(R.string.search_from_link) else null,
            ) {
                openLink(target ?: PixivLink.InvalidId)
            }
        row.rowBadge.setCardBackgroundColor(MaterialColors.getColor(row.root, MaterialR.attr.colorPrimaryContainer))
        row.rowIcon.imageTintList = ColorStateList.valueOf(MaterialColors.getColor(row.root, MaterialR.attr.colorOnPrimaryContainer))
    }

    private fun addSuggestion(
        @DrawableRes icon: Int,
        title: String,
        subtitle: String? = null,
        fill: (() -> Unit)? = null,
        select: () -> Unit,
    ): ViewSearchRowBinding {
        val row = ViewSearchRowBinding.inflate(layoutInflater, binding.suggestionRows, false)
        row.rowIcon.setImageResource(icon)
        row.rowTitle.text = title
        row.rowSubtitle.text = subtitle
        row.rowSubtitle.isVisible = !subtitle.isNullOrBlank()
        row.root.setOnClickListener { select() }
        if (fill != null) {
            row.rowAction.isVisible = true
            row.rowAction.setIconResource(R.drawable.ic_search_fill)
            row.rowAction.contentDescription = getString(R.string.search_fill_tag, title)
            row.rowAction.setOnClickListener { fill() }
        }
        binding.suggestionRows.addView(row.root)
        return row
    }

    private fun setInputText(text: String) {
        binding.searchInput.setText(text)
        binding.searchInput.setSelection(text.length)
    }

    private fun openLink(link: PixivLink) {
        when (link) {
            is PixivTarget -> openTarget(link)
            PixivLink.InvalidId -> Toasty.show(R.string.wrong_id, Toast.LENGTH_LONG, context = this)
        }
    }

    private fun openTarget(target: PixivTarget) {
        hideKeyboard()
        target.open(this)
    }

    private fun searchHistory(record: String) {
        search(record.substringBefore('|'), record)
    }

    private fun search(
        word: String,
        historyWord: String = word,
    ) {
        if (word.isBlank()) return
        hideKeyboard()
        SearchRouter.startWordSearch(this, word.trim(), historyWord = historyWord.trim())
    }

    private fun hideKeyboard() {
        if (ViewCompat.getRootWindowInsets(binding.root)?.isVisible(WindowInsetsCompat.Type.ime()) == true) {
            keyboard.hide(WindowInsetsCompat.Type.ime())
        }
    }
}
