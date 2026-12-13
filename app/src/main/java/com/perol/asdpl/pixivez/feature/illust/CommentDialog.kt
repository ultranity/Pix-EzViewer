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

import android.os.Bundle
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.WindowManager
import android.widget.Toast
import androidx.core.graphics.drawable.toDrawable
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DividerItemDecoration
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.BaseDialogFragment
import com.perol.asdpl.pixivez.base.sharedElementOptions
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.model.CommentsBean
import com.perol.asdpl.pixivez.databinding.DialogCommentBinding
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.argument
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.paging.LoadState
import com.perol.asdpl.pixivez.ui.common.paging.NextUrlPager
import com.perol.asdpl.pixivez.ui.common.paging.Page
import com.perol.asdpl.pixivez.ui.common.paging.PagerFooterAdapter
import com.perol.asdpl.pixivez.ui.common.paging.loadMoreNearEnd
import com.perol.asdpl.pixivez.util.ClipBoardUtil
import com.perol.asdpl.pixivez.util.KotlinUtil.launchCatching
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import retrofit2.HttpException
import timber.log.Timber

class CommentDialog : BaseDialogFragment<DialogCommentBinding>() {
    private var pid: Int by argument()
    private var replyToCommentId: Int? = null
    private var replyToName: String? = null
    private val retrofit = RetrofitRepository.getInstance()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState?.containsKey(REPLY_ID) == true) {
            replyToCommentId = savedInstanceState.getInt(REPLY_ID)
            replyToName = savedInstanceState.getString(REPLY_NAME)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        replyToCommentId?.let {
            outState.putInt(REPLY_ID, it)
            outState.putString(REPLY_NAME, replyToName)
        }
    }

    private fun submitComment(
        pager: NextUrlPager<CommentsBean>,
        submitting: MutableStateFlow<Boolean>,
    ) {
        val draft = binding.edittextComment.text.toString()
        val text = draft.trim()
        if (text.isEmpty()) return
        val replyTo = replyToCommentId
        submitting.value = true
        lifecycleScope.launchCatching({
            retrofit.api.postIllustComment(pid, text, replyTo)
        }, {
            FeedbackKind.Comment.toast(R.string.comment_successful, context = requireContext())
            // A new draft may have been started while the previous request was in flight.
            if (replyTo == replyToCommentId && binding.edittextComment.text.toString() == draft) {
                binding.edittextComment.setText("")
                clearReplyTarget()
            }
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
        window.attributes = params
        window.setBackgroundDrawable(
            ThemeUtil.getAttrColor(requireContext(), android.R.attr.colorBackground).toDrawable(),
        )
    }

    override fun onCreateDialogBinding(builder: MaterialAlertDialogBuilder) {
        replyToName?.let(::showReplyTarget)
        val commentAdapter =
            CommentAdapter(
                onCommentClick = { comment ->
                    if (comment.comment.isNotBlank()) {
                        MaterialDialogs(requireContext()).show {
                            setMessage(comment.comment)
                            setNeutralButton(android.R.string.copy) { _, _ ->
                                ClipBoardUtil.putTextIntoClipboard(requireContext(), comment.comment)
                            }
                            confirmButton()
                        }
                    }
                },
                onUserClick = { comment, view ->
                    val options = requireActivity().sharedElementOptions(view)
                    UserMActivity.start(requireContext(), comment.user.id, options)
                },
                onReplyClick = { comment ->
                    binding.edittextComment.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (replyToCommentId == comment.id) {
                        clearReplyTarget()
                    } else {
                        replyToCommentId = comment.id
                        showReplyTarget(comment.user.name ?: comment.user.id.toString())
                        binding.edittextComment.requestFocus()
                    }
                },
            )
        val pager =
            NextUrlPager(
                firstPage = {
                    retrofit.api.getIllustComments(pid, 0, true).let { Page(it.comments, it.next_url) }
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
        val hasDraftText = MutableStateFlow(false)
        binding.edittextComment.doAfterTextChanged { text ->
            hasDraftText.value = !text.isNullOrBlank()
        }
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
            addItemDecoration(DividerItemDecoration(context, DividerItemDecoration.VERTICAL))
        }
        val scheduleLoad =
            binding.recyclerviewComments.loadMoreNearEnd(
                canLoad = { pager.state.value.loadState == LoadState.Idle && pager.state.value.nextUrl != null },
                loadMore = loadMore,
            )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(pager.state, submitting, hasDraftText) { state, posting, hasText ->
                    Triple(state, posting, hasText)
                }.collect { (state, isSubmitting, hasText) ->
                    commentAdapter.submitList(state.items) {
                        footerAdapter.render(state, hasItems = state.items.isNotEmpty() || state.loadState is LoadState.Error)
                        scheduleLoad()
                    }
                    binding.button.isEnabled = hasText && !isSubmitting && state.loadState != LoadState.LoadingFirst
                }
            }
        }
        binding.button.setOnClickListener { view ->
            if (!submitting.value && !binding.edittextComment.text.isNullOrBlank()) {
                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                submitComment(pager, submitting)
            }
        }
        binding.button.isEnabled = false
        lifecycleScope.launch { pager.refresh() }
    }

    private fun showReplyTarget(name: String) {
        replyToName = name
        binding.commentInputLayout.apply {
            hint = getString(R.string.reply_to) + ": " + name
            endIconMode = TextInputLayout.END_ICON_CUSTOM
            setEndIconDrawable(R.drawable.ic_close_black_24dp)
            setEndIconContentDescription(android.R.string.cancel)
            setEndIconOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                clearReplyTarget()
            }
        }
    }

    private fun clearReplyTarget() {
        replyToCommentId = null
        replyToName = null
        binding.commentInputLayout.hint = null
        binding.commentInputLayout.endIconMode = TextInputLayout.END_ICON_NONE
        binding.commentInputLayout.setEndIconOnClickListener(null)
    }

    companion object {
        private const val REPLY_ID = "reply_id"
        private const val REPLY_NAME = "reply_name"

        fun newInstance(pid: Int): CommentDialog = CommentDialog().apply { this.pid = pid }
    }
}
