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

import android.app.ActivityOptions
import android.util.Pair
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseDialogFragment
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.model.CommentsBean
import com.perol.asdpl.pixivez.databinding.DialogCommentBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import retrofit2.HttpException
import timber.log.Timber

// TODO: Refactor as Bottom Sheet
// TODO: comment select emoji
// TODO: panel helper
class CommentDialog : BaseDialogFragment<DialogCommentBinding>() {
    private var pid: Int by argument()
    private var replyToCommentId: Int? = null
    private val retrofit = RetrofitRepository.getInstance()

    private fun submitComment(
        pager: NextUrlPager<CommentsBean>,
        submitting: MutableStateFlow<Boolean>,
    ) {
        val text = binding.edittextComment.text.toString()
        val replyTo = replyToCommentId
        submitting.value = true
        lifecycleScope.launchCatching({
            retrofit.api.postIllustComment(pid, text, replyTo)
        }, {
            Toasty.show(R.string.comment_successful, context = requireContext())
            binding.edittextComment.setText("")
            replyToCommentId = null
            binding.edittextComment.hint = ""
            pager.refresh()
            submitting.value = false
        }, { error ->
            submitting.value = false
            if ((error as? HttpException)?.code() == 403) {
                Toasty.show(R.string.rate_limited, Toast.LENGTH_LONG, context = requireContext())
            } else {
                val message = "Failed to submit a comment for $pid"
                Timber.tag("Comment").e(error, message)
                Toasty.show(message + (error.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
            }
        })
    }

    override fun onStart() {
        super.onStart()
        val window = dialog!!.window
        val params = window!!.attributes
        params.gravity = Gravity.BOTTOM
        params.width = WindowManager.LayoutParams.MATCH_PARENT
        // params.height = screenHeightPx()/2
        window.attributes = params
        window.setBackgroundDrawable(
            ThemeUtil.getAttrColor(requireContext(), android.R.attr.colorBackground).toDrawable(),
        )
    }

    override fun onCreateDialogBinding(builder: MaterialAlertDialogBuilder) {
        val commentAdapter =
            CommentAdapter(
                onCommentClick = { comment ->
                    MaterialDialogs(requireContext()).show { setMessage(comment.comment) }
                },
                onUserClick = { comment, view ->
                    val options =
                        if (appSettings.animation) {
                            ActivityOptions
                                .makeSceneTransitionAnimation(
                                    requireActivity(),
                                    Pair(view, "shared_element_container"),
                                ).toBundle()
                        } else {
                            null
                        }
                    UserMActivity.start(requireContext(), comment.user.id, options)
                },
                onReplyClick = { comment ->
                    replyToCommentId = comment.id
                    binding.edittextComment.hint = getString(R.string.reply_to) + ":" + comment.user.name
                },
            )
        val pager =
            NextUrlPager(
                firstPage = {
                    retrofit.api.getIllustComments(pid, 0, true).let {
                        Toasty.show("${it.comments.size}/${it.total_comments} comments in total")
                        Page(it.comments, it.next_url)
                    }
                },
                nextPage = { url -> retrofit.getNextIllustComments(url).let { Page(it.comments, it.next_url) } },
            )
        val loadMore: () -> Unit = {
            lifecycleScope.launch {
                if (pager.state.value.loadState is LoadState.Error) {
                    pager.retry()
                } else {
                    pager.loadMore()
                }
            }
        }
        val footerAdapter = PagerFooterAdapter(loadMore)
        val submitting = MutableStateFlow(false)
        binding.recyclerviewComments.apply {
            adapter = ConcatAdapter(commentAdapter, footerAdapter)
            isNestedScrollingEnabled = false
            layoutManager =
                GridLayoutManager(
                    context,
                    resources.configuration.orientation,
                    RecyclerView.VERTICAL,
                    false,
                ).apply {
                    spanSizeLookup =
                        object : GridLayoutManager.SpanSizeLookup() {
                            override fun getSpanSize(position: Int) = if (position >= commentAdapter.itemCount) spanCount else 1
                        }
                }
            addItemDecoration(DividerItemDecoration(context, DividerItemDecoration.HORIZONTAL))
            // layoutParams.height = screenHeightPx()/2 - 50
        }
        val scheduleLoad =
            binding.recyclerviewComments.loadMoreNearEnd(
                canLoad = { pager.state.value.loadState == LoadState.Idle && pager.state.value.nextUrl != null },
                loadMore = loadMore,
            )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(pager.state, submitting) { state, posting -> state to posting }.collect { (state, isSubmitting) ->
                    commentAdapter.submitList(state.items) {
                        footerAdapter.render(state, hasItems = state.items.isNotEmpty() || state.loadState is LoadState.Error)
                        scheduleLoad()
                    }
                    binding.button.isEnabled = !isSubmitting && state.loadState != LoadState.LoadingFirst
                }
            }
        }
        binding.button.setOnClickListener {
            if (!submitting.value && !binding.edittextComment.text.isNullOrBlank()) {
                submitComment(pager, submitting)
            }
        }
        binding.button.isEnabled = false
        lifecycleScope.launch { pager.refresh() }
    }

    companion object {
        fun newInstance(pid: Int): CommentDialog = CommentDialog().apply { this.pid = pid }
    }
}
