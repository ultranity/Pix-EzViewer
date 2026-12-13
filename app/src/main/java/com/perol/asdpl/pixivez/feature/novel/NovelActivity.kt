package com.perol.asdpl.pixivez.feature.novel

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.AlignmentSpan
import android.text.style.ClickableSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.viewModels
import androidx.core.text.HtmlCompat
import androidx.core.view.doOnNextLayout
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DataSource
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.drawable.DrawableTransitionOptions.withCrossFade
import com.bumptech.glide.request.RequestListener
import com.bumptech.glide.request.target.Target
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.IntentActivity
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.Novel
import com.perol.asdpl.pixivez.data.model.NovelNaviItem
import com.perol.asdpl.pixivez.databinding.ActivityNovelBinding
import com.perol.asdpl.pixivez.databinding.ViewNovelChunkBinding
import com.perol.asdpl.pixivez.databinding.ViewNovelHeaderBinding
import com.perol.asdpl.pixivez.databinding.ViewNovelImageBinding
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.search.SearchRouter
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.dp

// 小说阅读页:头部(标题/作者/标签)+ 图文分块正文(标记渲染见 NovelMarkup),
// 字号记忆、收藏 toggle、系列上/下一篇
class NovelActivity : RinkActivity() {
    private lateinit var binding: ActivityNovelBinding
    private val viewModel: NovelViewModel by viewModels()
    private val adapter =
        NovelReaderAdapter(
            onJumpToPage = ::scrollToPage,
            onRetryImageMap = { viewModel.loadText(novelId) },
            onSearchTag = { SearchRouter.startWordSearch(this, it, novel = true) },
        )
    private var novelId: Int = 0
    private var prev: NovelNaviItem? = null
    private var next: NovelNaviItem? = null
    private var textSize: Float = appSettings.novelTextSize
    private var chapters: List<NovelChapter> = emptyList()
    private var chapterPosition = -1

    // 进度恢复只在首次数据就绪时执行一次
    private var progressRestored = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityNovelBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = getString(R.string.novel)

        novelId = intent.getIntExtra(EXTRA_NOVEL_ID, 0)
        adapter.textSize = textSize
        binding.novelRecycler.adapter = adapter
        binding.novelRecycler.addItemDecoration(
            object : RecyclerView.ItemDecoration() {
                override fun getItemOffsets(
                    outRect: Rect,
                    view: View,
                    parent: RecyclerView,
                    state: RecyclerView.State,
                ) {
                    val position = parent.getChildAdapterPosition(view)
                    if (chapters.isNotEmpty() && position != RecyclerView.NO_POSITION && position == state.itemCount - 1) {
                        outRect.bottom = 72.dp
                    }
                }
            },
        )
        binding.chapterFab.setOnClickListener { showChapters() }
        binding.novelRecycler.addOnScrollListener(
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) = updateChapterProgress()
            },
        )
        applyReaderTheme()

        initObserver()
        binding.novelRetry.setOnClickListener { viewModel.loadText(novelId) }
        viewModel.load(novelId)
    }

    override fun applyContentInsets(content: View) {
        applySafeContentInsets(content, binding.novelRecycler, listOf(binding.chapterFab))
    }

    // 背景主题:(背景色, 正文色);0=跟随主题走 XML/theme 默认
    private val bgThemes =
        listOf(
            0 to null, // follow(不覆盖)
            0xFFFAF7EF.toInt() to 0xFF333333.toInt(), // paper
            0xFFF0E4CC.toInt() to 0xFF5B4636.toInt(), // sepia
            0xFF000000.toInt() to 0xFFB0B0B0.toInt(), // black
        )

    private fun applyReaderTheme() {
        val bg = appSettings.novelBackground
        val (color, textColor) = bgThemes.getOrElse(bg) { bgThemes[0] }
        if (bg != 0) binding.root.setBackgroundColor(color)
        adapter.chunkTextColor = textColor
        adapter.lineSpacing = appSettings.novelLineSpacing
        adapter.notifyItemRangeChanged(1, adapter.chunks.size)
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun initObserver() {
        viewModel.bodyLoading.observe(this) { loading ->
            binding.novelLoading.visibility = if (loading) View.VISIBLE else View.GONE
            binding.novelRetry.isEnabled = !loading
            adapter.setImageMapLoading(loading)
        }
        viewModel.bodyFailed.observe(this) { failed ->
            binding.novelBodyError.visibility = if (failed) View.VISIBLE else View.GONE
        }
        viewModel.novel.observe(this) {
            adapter.novel = it
            adapter.notifyItemChanged(0)
        }
        viewModel.bookmarked.observe(this) { invalidateOptionsMenu() }
        viewModel.body.observe(this) { body ->
            adapter.submitChunks(body.chunks)
            chapters = body.chapters
            chapterPosition = -1
            binding.chapterFab.visibility = if (chapters.isEmpty()) View.GONE else View.VISIBLE
            adapter.notifyDataSetChanged()
            updateChapterProgress(force = true)
            if (!progressRestored && body.chunks.isNotEmpty()) {
                progressRestored = true
                NovelProgressStore.load(novelId)?.let { p ->
                    (binding.novelRecycler.layoutManager as LinearLayoutManager)
                        .scrollToPositionWithOffset(p.position, p.offset)
                }
            }
        }
        viewModel.web.observe(this) { web ->
            prev = web?.seriesNavigation?.prevNovel
            next = web?.seriesNavigation?.nextNovel
            invalidateOptionsMenu()
        }
    }

    override fun onPause() {
        super.onPause()
        val lm = binding.novelRecycler.layoutManager as LinearLayoutManager
        val pos = lm.findFirstVisibleItemPosition()
        if (pos <= 0 || adapter.chunks.isEmpty()) return // header 处/未加载不记
        val offset = lm.findViewByPosition(pos)?.top ?: 0
        NovelProgressStore.save(novelId, pos, offset)
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_novel, menu)
        return true
    }

    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        // 收藏态用图标透明度区分(仅有一枚心形图标)
        menu.findItem(R.id.action_novel_bookmark).icon?.alpha =
            if (viewModel.bookmarked.value == true) 255 else 90
        menu.findItem(R.id.action_novel_prev).isVisible = prev != null
        menu.findItem(R.id.action_novel_next).isVisible = next != null
        return super.onPrepareOptionsMenu(menu)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
            R.id.action_novel_bookmark -> {
                binding.toolbar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                viewModel.toggleBookmark(novelId)
            }
            R.id.action_novel_comments -> NovelCommentsDialog.newInstance(novelId).show(supportFragmentManager, "novel_comments")
            R.id.action_novel_font_larger -> changeFont(2f)
            R.id.action_novel_font_smaller -> changeFont(-2f)
            R.id.action_novel_prev -> prev?.let(::openNovel)
            R.id.action_novel_next -> next?.let(::openNovel)
            R.id.action_novel_bg -> {
                val labels =
                    arrayOf(
                        getString(R.string.novel_bg_follow),
                        getString(R.string.novel_bg_paper),
                        getString(R.string.novel_bg_sepia),
                        getString(R.string.novel_bg_black),
                    )
                val cur = appSettings.novelBackground
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.novel_background)
                    .setSingleChoiceItems(labels, cur) { d, i ->
                        appSettings.novelBackground = i
                        d.dismiss()
                        // 跟随主题需要清掉已染的背景,直接重建最干净
                        recreate()
                    }.show()
            }
            R.id.action_novel_line_space -> {
                val values = floatArrayOf(1.2f, 1.4f, 1.8f)
                val labels = arrayOf("1.2", "1.4", "1.8")
                val cur =
                    values
                        .indexOfFirst {
                            it == appSettings.novelLineSpacing
                        }.coerceAtLeast(0)
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.novel_line_space)
                    .setSingleChoiceItems(labels, cur) { d, i ->
                        appSettings.novelLineSpacing = values[i]
                        applyReaderTheme()
                        d.dismiss()
                    }.show()
            }
            R.id.action_novel_share -> share()
            else -> return super.onOptionsItemSelected(item)
        }
        return true
    }

    private fun changeFont(delta: Float) {
        val updated = (textSize + delta).coerceIn(MIN_TEXT_SIZE, MAX_TEXT_SIZE)
        if (updated == textSize) return
        textSize = updated
        binding.toolbar.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        adapter.textSize = textSize
        adapter.notifyItemRangeChanged(1, adapter.chunks.size)
        appSettings.novelTextSize = textSize
    }

    // [jump:N] N 为 1 起页号;目标 = 首个 page==N-1 的块(header 占位 +1)
    private fun scrollToPage(page: Int) {
        val idx = adapter.chunks.indexOfFirst { it.page == page - 1 }
        if (idx < 0) return
        (binding.novelRecycler.layoutManager as LinearLayoutManager)
            .scrollToPositionWithOffset(1 + idx, 0)
    }

    private fun showChapters() {
        if (chapters.isEmpty()) return
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.novel_chapters)
            .setSingleChoiceItems(chapters.map { it.title }.toTypedArray(), chapterPosition) { dialog, index ->
                dialog.dismiss()
                scrollToChapter(chapters[index])
            }.show()
    }

    private fun updateChapterProgress(force: Boolean = false) {
        if (chapters.isEmpty()) return
        val recycler = binding.novelRecycler
        val layoutManager = recycler.layoutManager as LinearLayoutManager
        val position = layoutManager.findFirstVisibleItemPosition()
        val textView = layoutManager.findViewByPosition(position) as? TextView
        val visibleTextOffset =
            textView?.layout?.let { layout ->
                val visibleTop = (recycler.paddingTop - textView.top - textView.totalPaddingTop).coerceAtLeast(0)
                layout.getLineStart(layout.getLineForVertical(visibleTop))
            } ?: 0
        val nextPosition =
            chapters.indexOfLast {
                it.adapterPosition < position || (it.adapterPosition == position && it.textOffset <= visibleTextOffset)
            }
        if (!force && nextPosition == chapterPosition && binding.chapterFab.text.isNotEmpty()) return
        chapterPosition = nextPosition
        val progress = getString(R.string.novel_chapter_progress, chapterPosition + 1, chapters.size)
        binding.chapterFab.text = progress
        binding.chapterFab.contentDescription =
            if (chapterPosition < 0) {
                getString(R.string.novel_chapters) + ", " + progress
            } else {
                getString(R.string.novel_chapter_current, chapterPosition + 1, chapters.size, chapters[chapterPosition].title)
            }
    }

    private fun scrollToChapter(chapter: NovelChapter) {
        binding.chapterFab.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        val recycler = binding.novelRecycler
        val layoutManager = recycler.layoutManager as LinearLayoutManager
        recycler.doOnNextLayout {
            val textView = layoutManager.findViewByPosition(chapter.adapterPosition) as? TextView ?: return@doOnNextLayout
            val layout = textView.layout ?: return@doOnNextLayout
            val line = layout.getLineForOffset(chapter.textOffset)
            recycler.scrollBy(0, textView.top + textView.totalPaddingTop + layout.getLineTop(line) - recycler.paddingTop)
            updateChapterProgress(force = true)
        }
        layoutManager.scrollToPositionWithOffset(chapter.adapterPosition, 0)
    }

    private fun openNovel(item: NovelNaviItem) {
        if (!item.viewable) return
        start(this, item.id)
        finish()
    }

    private fun share() {
        val url = "https://www.pixiv.net/novel/show.php?id=$novelId"
        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, url)
                },
                getString(R.string.share),
            ),
        )
    }

    companion object {
        private const val EXTRA_NOVEL_ID = "novel_id"
        private const val MIN_TEXT_SIZE = 12f
        private const val MAX_TEXT_SIZE = 32f

        fun start(
            context: Context,
            novelId: Int,
        ) {
            context.startActivity(
                Intent(context, NovelActivity::class.java).putExtra(EXTRA_NOVEL_ID, novelId),
            )
        }
    }
}

// 正文分块适配器:0=头部,其后 Text/Image 两种块。
// Text 块 bind 时 tokenize→Spannable,测量摊到滚动过程,长文不阻塞主线程
private class NovelReaderAdapter(
    private val onJumpToPage: (Int) -> Unit,
    private val onRetryImageMap: () -> Unit,
    private val onSearchTag: (String) -> Unit,
) : RecyclerView.Adapter<NovelReaderAdapter.VH>() {
    class VH(
        val binding: ViewBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    var novel: Novel? = null
    var chunks: List<NovelChunk> = emptyList()
        private set
    private val renderedSpans = HashMap<Int, CharSequence>()
    var textSize: Float = 16f

    // 背景主题联动的正文颜色/行距;null = 跟随 XML 默认
    var chunkTextColor: Int? = null
    var lineSpacing: Float = 1.4f
    private var imageMapLoading = false

    fun submitChunks(newChunks: List<NovelChunk>) {
        chunks = newChunks
        renderedSpans.clear()
    }

    fun setImageMapLoading(loading: Boolean) {
        if (imageMapLoading == loading) return
        imageMapLoading = loading
        chunks.forEachIndexed { index, chunk ->
            if (chunk is NovelChunk.Image && chunk.url == null) notifyItemChanged(index + 1)
        }
    }

    override fun getItemViewType(position: Int) =
        when {
            position == 0 -> TYPE_HEADER
            chunks[position - 1] is NovelChunk.Image -> TYPE_IMAGE
            else -> TYPE_CHUNK
        }

    override fun getItemCount() = 1 + chunks.size

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): VH {
        val inflater = LayoutInflater.from(parent.context)
        return VH(
            when (viewType) {
                TYPE_HEADER -> ViewNovelHeaderBinding.inflate(inflater, parent, false)
                TYPE_IMAGE -> ViewNovelImageBinding.inflate(inflater, parent, false)
                else -> ViewNovelChunkBinding.inflate(inflater, parent, false)
            },
        )
    }

    override fun onBindViewHolder(
        holder: VH,
        position: Int,
    ) {
        when (val b = holder.binding) {
            is ViewNovelHeaderBinding -> bindHeader(b)
            is ViewNovelImageBinding -> bindImage(b, chunks[position - 1] as NovelChunk.Image)
            is ViewNovelChunkBinding -> {
                b.novelChunk.textSize = textSize
                b.novelChunk.setLineSpacing(0f, lineSpacing)
                chunkTextColor?.let { b.novelChunk.setTextColor(it) }
                val chunkIndex = position - 1
                val spanned =
                    renderedSpans.getOrPut(chunkIndex) {
                        renderSpans((chunks[chunkIndex] as NovelChunk.Text).text)
                    }
                // 复用后的可选中 TextView 长按会失灵,重置一次可选中态恢复
                b.novelChunk.setTextIsSelectable(false)
                b.novelChunk.text = spanned
                b.novelChunk.setTextIsSelectable(true)
                // 选中态之后设 movementMethod,链接与长按选择并存
                b.novelChunk.movementMethod = LinkMovementMethod.getInstance()
            }
        }
    }

    @SuppressLint("SetTextI18n")
    private fun bindHeader(b: ViewNovelHeaderBinding) {
        val n = novel ?: return
        b.novelTitle.text = n.title
        b.novelAuthor.text = n.user.name
        b.novelAuthor.setOnClickListener {
            UserMActivity.start(b.root.context, n.user.id)
        }
        b.novelMeta.text = "${n.text_length} · ♥ ${n.total_bookmarks}"
        b.novelSeries.visibility = if (n.series != null) View.VISIBLE else View.GONE
        b.novelSeries.text = n.series?.title
        b.novelCaption.visibility = if (n.caption.isBlank()) View.GONE else View.VISIBLE
        b.novelCaption.text = HtmlCompat.fromHtml(n.caption, HtmlCompat.FROM_HTML_MODE_LEGACY)
        b.novelTags.removeAllViews()
        for (tag in n.tags) {
            b.novelTags.addView(
                Chip(b.root.context).apply {
                    text = tag.name
                    setOnClickListener { onSearchTag(tag.name) }
                },
            )
        }
    }

    private fun bindImage(
        b: ViewNovelImageBinding,
        chunk: NovelChunk.Image,
    ) {
        val image = b.novelImage
        val requestManager = Glide.with(image)
        requestManager.clear(image)
        image.updateLayoutParams<ViewGroup.LayoutParams> {
            height = (image.resources.displayMetrics.widthPixels * 0.72f).toInt().coerceIn(128.dp, 320.dp)
        }
        val artworkId = chunk.illustId
        image.setOnClickListener(
            artworkId?.let { id -> View.OnClickListener { PictureActivity.start(image.context, id) } },
        )
        image.isClickable = artworkId != null
        image.isFocusable = artworkId != null
        val url = chunk.url
        if (url == null) {
            b.novelImageLoading.visibility = if (imageMapLoading) View.VISIBLE else View.GONE
            b.novelImageRetry.visibility = if (imageMapLoading) View.GONE else View.VISIBLE
            b.novelImageRetry.setOnClickListener { onRetryImageMap() }
        } else {
            b.novelImageRetry.setOnClickListener { loadImage(b, url) }
            loadImage(b, url)
        }
    }

    private fun loadImage(
        b: ViewNovelImageBinding,
        url: String,
    ) {
        b.novelImageLoading.visibility = View.VISIBLE
        b.novelImageRetry.visibility = View.GONE
        Glide
            .with(b.novelImage)
            .load(url)
            .transition(withCrossFade())
            .listener(
                object : RequestListener<Drawable> {
                    override fun onLoadFailed(
                        e: GlideException?,
                        model: Any?,
                        target: Target<Drawable>,
                        isFirstResource: Boolean,
                    ): Boolean {
                        b.novelImageLoading.visibility = View.GONE
                        b.novelImageRetry.visibility = View.VISIBLE
                        return false
                    }

                    override fun onResourceReady(
                        resource: Drawable,
                        model: Any,
                        target: Target<Drawable>,
                        dataSource: DataSource,
                        isFirstResource: Boolean,
                    ): Boolean {
                        b.novelImageLoading.visibility = View.GONE
                        b.novelImageRetry.visibility = View.GONE
                        b.novelImage.updateLayoutParams<ViewGroup.LayoutParams> { height = ViewGroup.LayoutParams.WRAP_CONTENT }
                        return false
                    }
                },
            ).into(b.novelImage)
    }

    // token → Spannable:chapter 加粗放大居中,ruby 括注,jumpuri/jump 可点
    private fun renderSpans(text: String): CharSequence {
        val sb = SpannableStringBuilder()
        for (t in tokenize(text)) {
            when (t) {
                is NovelToken.Plain, is NovelToken.Ruby -> sb.append(t.visibleText(sb))
                is NovelToken.Chapter -> {
                    val append =
                        chapterSpanAppend(
                            existingLength = sb.length,
                            existingEndsWithNewline = sb.isNotEmpty() && sb.last() == '\n',
                            title = t.title,
                        )
                    sb.append(append.text)
                    sb.setSpan(StyleSpan(Typeface.BOLD), append.start, append.endExclusive, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(RelativeSizeSpan(1.25f), append.start, append.endExclusive, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    sb.setSpan(
                        AlignmentSpan.Standard(Layout.Alignment.ALIGN_CENTER),
                        append.start,
                        append.endExclusive,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                is NovelToken.JumpUri -> {
                    val start = sb.length
                    sb.append(t.visibleText(sb))
                    sb.setSpan(
                        object : ClickableSpan() {
                            override fun onClick(widget: View) = IntentActivity.start(widget.context, t.url)
                        },
                        start,
                        sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                is NovelToken.ArtworkLink -> {
                    val start = sb.length
                    sb.append(t.visibleText(sb))
                    sb.setSpan(
                        object : ClickableSpan() {
                            override fun onClick(widget: View) = PictureActivity.start(widget.context, t.id)
                        },
                        start,
                        sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
                is NovelToken.JumpPage -> {
                    val start = sb.length
                    sb.append(t.visibleText(sb))
                    sb.setSpan(
                        object : ClickableSpan() {
                            override fun onClick(widget: View) = onJumpToPage(t.page)
                        },
                        start,
                        sb.length,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
                    )
                }
            }
        }
        return sb
    }

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_CHUNK = 1
        private const val TYPE_IMAGE = 2
    }
}
