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

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.viewpager.widget.ViewPager
import com.google.android.material.transition.platform.MaterialArcMotion
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.ActivityPictureBinding
import com.perol.asdpl.pixivez.ui.common.paging.PagerSessionRegistry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class PictureActivity : RinkActivity() {
    companion object {
        private const val ARG_ILLUSTIDLIST = "illustidlist"
        private const val ARG_POSITION = "position"
        private const val ARG_PAGER_KEY = "pagerKey"
        internal const val ARG_SHARE_WORK_ACTION = "shareWorkAction"
        const val ARG_THUMB_HINT = "SquareThumbHint"

        /** Width of the list cell the works were opened from; the preview reuses that cached thumbnail. */
        const val ARG_THUMB_WIDTH = "thumbWidth"

        fun start(
            context: Context,
            ids: IntArray,
            position: Int,
            pagerKey: String? = null,
            squareThumbHint: Boolean = false,
            options: Bundle? = null,
            shareWorkAction: Boolean = false,
            thumbWidth: Int = 0,
        ) {
            val intent = intentFor(context, ids, position, pagerKey, squareThumbHint)
            if (shareWorkAction) intent.putExtra(ARG_SHARE_WORK_ACTION, true)
            if (thumbWidth > 0) intent.putExtra(ARG_THUMB_WIDTH, thumbWidth)
            context.startActivity(intent, options)
        }

        fun start(
            context: Context,
            id: Int,
            options: Bundle? = null,
        ) = start(context, intArrayOf(id), 0, options = options)

        internal fun intentFor(
            context: Context,
            ids: IntArray,
            position: Int = 0,
            pagerKey: String? = null,
            squareThumbHint: Boolean = false,
        ): Intent =
            Intent(context, PictureActivity::class.java).setAction("pic.view").apply {
                putExtra(ARG_ILLUSTIDLIST, ids)
                putExtra(ARG_POSITION, position)
                if (pagerKey != null) putExtra(ARG_PAGER_KEY, pagerKey)
                if (squareThumbHint) putExtra(ARG_THUMB_HINT, true)
            }
    }

    private var ids = intArrayOf()
    private var loadMoreJob: Job? = null
    private lateinit var picturePagerAdapter: PicturePagerAdapter

    private lateinit var binding: ActivityPictureBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.sharedElementEnterTransition?.let { configuredTransition ->
            val transitionTarget =
                if (intent.getBooleanExtra(ARG_SHARE_WORK_ACTION, false)) {
                    R.id.work_action_fab
                } else {
                    android.R.id.content
                }
            window.sharedElementEnterTransition =
                MaterialContainerTransform(this, true).apply {
                    duration = configuredTransition.duration
                    interpolator = configuredTransition.interpolator
                    pathMotion = MaterialArcMotion()
                    addTarget(transitionTarget)
                }
        }
        binding = ActivityPictureBinding.inflate(layoutInflater)
        setContentView(binding.root)
        if (appSettings.showPictureActionBar) {
            setSupportActionBar(binding.toolbar)
            supportActionBar!!.setDisplayHomeAsUpEnabled(true)
            supportActionBar!!.setDisplayShowTitleEnabled(false)
        } else {
            binding.toolbar.visibility = View.GONE
        }
        val initialIds =
            savedInstanceState?.getIntArray(ARG_ILLUSTIDLIST)
                ?: intent.getIntArrayExtra(ARG_ILLUSTIDLIST)
        if (initialIds == null || initialIds.isEmpty()) {
            finish()
            return
        }
        ids = initialIds
        val position = savedInstanceState?.getInt(ARG_POSITION) ?: intent.getIntExtra(ARG_POSITION, 0)
        picturePagerAdapter = PicturePagerAdapter(supportFragmentManager, ids)
        binding.viewpagePicture.adapter = picturePagerAdapter
        binding.viewpagePicture.currentItem = position.coerceIn(ids.indices)
        binding.viewpagePicture.addOnPageChangeListener(
            object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    loadMoreAtEnd()
                }
            },
        )
        val hasSharedElementTransition = window.sharedElementEnterTransition != null
        if (intent.getBooleanExtra(ARG_SHARE_WORK_ACTION, false)) {
            ActivityCompat.setEnterSharedElementCallback(this, null)
            window.sharedElementReturnTransition = window.sharedElementEnterTransition?.clone()
            if (hasSharedElementTransition) {
                supportPostponeEnterTransition()
                binding.viewpagePicture.doOnPreDraw { supportStartPostponedEnterTransition() }
            }
        } else if (hasSharedElementTransition) {
            supportPostponeEnterTransition()
        }
        loadMoreAtEnd()
    }

    private fun loadMoreAtEnd() {
        if (loadMoreJob?.isActive == true || binding.viewpagePicture.currentItem != ids.lastIndex) return
        val key = intent.getStringExtra(ARG_PAGER_KEY) ?: return
        val loadMore = PagerSessionRegistry.loadMore(key) ?: return
        loadMoreJob =
            lifecycleScope.launch {
                val updated = appendNewIds(ids, loadMore(ids.toSet()))
                if (updated.size != ids.size) {
                    ids = updated
                    picturePagerAdapter.submitIds(updated)
                }
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putIntArray(ARG_ILLUSTIDLIST, ids)
        outState.putInt(ARG_POSITION, binding.viewpagePicture.currentItem)
        super.onSaveInstanceState(outState)
    }

    override fun applyContentInsets(content: View) {
        val needStatusBar = appSettings.showPictureStatusBar
        val rootPaddingLeft = content.paddingLeft
        val rootPaddingTop = content.paddingTop
        val rootPaddingRight = content.paddingRight
        val toolbarPaddingTop = binding.toolbar.paddingTop
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val safeInsets =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            val topInset = if (needStatusBar) safeInsets.top else 0
            content.updatePadding(
                left = rootPaddingLeft + safeInsets.left,
                top = rootPaddingTop + topInset,
                right = rootPaddingRight + safeInsets.right,
            )
            binding.toolbar.updatePadding(
                top = toolbarPaddingTop + if (needStatusBar) 0 else safeInsets.top,
            )
            insets.inset(safeInsets.left, topInset, safeInsets.right, 0)
        }
        ViewCompat.requestApplyInsets(content)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home ->
                finishAfterTransition()
        }
        return super.onOptionsItemSelected(item)
    }
}

internal fun appendNewIds(
    current: IntArray,
    additions: IntArray,
): IntArray {
    val known = current.toHashSet()
    return current + additions.filter { known.add(it) }.toIntArray()
}
