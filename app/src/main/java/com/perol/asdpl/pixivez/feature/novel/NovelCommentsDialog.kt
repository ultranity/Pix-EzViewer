package com.perol.asdpl.pixivez.feature.novel

import android.os.Bundle
import android.text.Html
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.model.CommentsBean
import com.perol.asdpl.pixivez.databinding.DialogNovelCommentsBinding
import com.perol.asdpl.pixivez.databinding.ViewNovelCommentBinding
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.EmojiUtil
import com.perol.asdpl.pixivez.ui.common.GlideAssetsImageGetter
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class NovelCommentsDialog : BottomSheetDialogFragment() {
    private var novelId: Int by argument()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View = DialogNovelCommentsBinding.inflate(inflater, container, false).root

    override fun onViewCreated(
        view: View,
        savedInstanceState: Bundle?,
    ) {
        super.onViewCreated(view, savedInstanceState)
        val views = DialogNovelCommentsBinding.bind(view)
        ViewCompat.setAccessibilityPaneTitle(view, getString(R.string.view_comment))
        val scope = viewLifecycleOwner.lifecycleScope
        val repository = RetrofitRepository.getInstance()
        val pager =
            NextUrlPager(
                firstPage = { repository.api.getNovelComments(novelId).let { Page(it.comments, it.next_url) } },
                nextPage = { url -> repository.getNextIllustComments(url).let { Page(it.comments, it.next_url) } },
            )
        val comments = NovelCommentAdapter { userId -> UserMActivity.start(requireActivity(), userId) }
        val loadMore: () -> Unit = {
            scope.launch {
                if (pager.state.value.loadState is LoadState.Error) pager.retry() else pager.loadMore()
            }
        }
        val footer = PagerFooterAdapter(loadMore)
        views.comments.apply {
            updateLayoutParams {
                val heightDp = minOf(320, resources.configuration.screenHeightDp / 2)
                height = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, heightDp.toFloat(), resources.displayMetrics).roundToInt()
            }
            layoutManager = LinearLayoutManager(context)
            adapter = ConcatAdapter(comments, footer)
        }
        val scheduleLoad =
            views.comments.loadMoreNearEnd(
                canLoad = { pager.state.value.let { it.loadState == LoadState.Idle && it.nextUrl != null } },
                loadMore = loadMore,
            )
        views.retry.setOnClickListener { scope.launch { pager.retry() } }
        scope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                pager.state.collect { state ->
                    val loading = state.loadState == LoadState.LoadingFirst
                    val firstPageFailed = (state.loadState as? LoadState.Error)?.isFirstPage == true
                    views.progress.isVisible = loading
                    views.retry.isVisible = firstPageFailed
                    views.empty.isVisible = state.loadState == LoadState.End && state.items.isEmpty()
                    comments.submitList(state.items) {
                        footer.render(state, hasItems = !firstPageFailed && (state.items.isNotEmpty() || state.nextUrl != null))
                        scheduleLoad()
                    }
                }
            }
        }
        scope.launch { pager.refresh() }
    }

    companion object {
        fun newInstance(novelId: Int) = NovelCommentsDialog().apply { this.novelId = novelId }
    }
}

private class NovelCommentAdapter(
    private val openUser: (Int) -> Unit,
) : ListAdapter<CommentsBean, NovelCommentAdapter.Holder>(Diff) {
    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ViewNovelCommentBinding.inflate(LayoutInflater.from(parent.context), parent, false), openUser)

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = holder.bind(getItem(position))

    class Holder(
        private val binding: ViewNovelCommentBinding,
        private val openUser: (Int) -> Unit,
    ) : RecyclerView.ViewHolder(binding.root) {
        fun bind(comment: CommentsBean): Unit =
            with(binding) {
                name.text = comment.user.name
                date.text = comment.date
                text.isVisible = comment.comment.isNotEmpty()
                val transformed = EmojiUtil.transform(comment.comment)
                text.text =
                    if (transformed == comment.comment) {
                        comment.comment
                    } else {
                        Html.fromHtml(transformed, GlideAssetsImageGetter(text, "Emoji"), null)
                    }

                val glide = Glide.with(root)
                glide
                    .load(comment.user.profile_image_urls.medium)
                    .placeholder(R.mipmap.ic_noimage_round)
                    .error(R.mipmap.ic_noimage_round)
                    .circleCrop()
                    .into(avatar)
                avatar.contentDescription = comment.user.name
                avatar.setOnClickListener { openUser(comment.user.id) }

                val stampUrl = comment.stamp?.stamp_url
                stamp.isVisible = stampUrl != null
                if (stampUrl == null) {
                    glide.clear(stamp)
                } else {
                    glide.load(stampUrl).into(stamp)
                }
            }
    }

    private object Diff : DiffUtil.ItemCallback<CommentsBean>() {
        override fun areItemsTheSame(
            oldItem: CommentsBean,
            newItem: CommentsBean,
        ) = oldItem.id == newItem.id

        override fun areContentsTheSame(
            oldItem: CommentsBean,
            newItem: CommentsBean,
        ) = oldItem.comment == newItem.comment &&
            oldItem.date == newItem.date &&
            oldItem.user.id == newItem.user.id &&
            oldItem.user.name == newItem.user.name &&
            oldItem.user.profile_image_urls.medium == newItem.user.profile_image_urls.medium &&
            oldItem.stamp?.stamp_url == newItem.stamp?.stamp_url
    }
}
