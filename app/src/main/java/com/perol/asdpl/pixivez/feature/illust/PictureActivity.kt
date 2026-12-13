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
import android.view.View
import androidx.core.app.ActivityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnPreDraw
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.viewpager.widget.ViewPager
import com.bumptech.glide.Glide
import com.google.android.material.color.MaterialColors
import com.google.android.material.transition.platform.MaterialArcMotion
import com.google.android.material.transition.platform.MaterialContainerTransform
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.WorkAction
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.databinding.ActivityPictureBinding
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.ui.common.SnackbarAnchor
import com.perol.asdpl.pixivez.ui.common.paging.PagerSessionRegistry
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import com.google.android.material.R as MaterialR

class PictureActivity :
    RinkActivity(),
    SnackbarAnchor {
    // Only the page in front is resumed (BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT).
    override fun snackbarAnchor(): View? =
        supportFragmentManager.fragments.firstNotNullOfOrNull { page ->
            (page as? PictureXFragment)?.takeIf { it.isResumed }?.snackbarAnchor()
        }

    companion object {
        private const val ARG_ILLUSTIDLIST = "illustidlist"
        private const val ARG_POSITION = "position"
        private const val ARG_PAGER_KEY = "pagerKey"
        private const val ARG_DOWNLOAD_PRIMARY = "downloadPrimary"
        private const val ARG_MAX_SANITY = "maxSanity"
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
            maxSanity: Int = Int.MAX_VALUE,
        ) {
            val intent = intentFor(context, ids, position, pagerKey, squareThumbHint)
            if (shareWorkAction) intent.putExtra(ARG_SHARE_WORK_ACTION, true)
            if (thumbWidth > 0) intent.putExtra(ARG_THUMB_WIDTH, thumbWidth)
            if (maxSanity != Int.MAX_VALUE) intent.putExtra(ARG_MAX_SANITY, maxSanity)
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

    internal lateinit var primaryAction: WorkAction
        private set

    private var ids = intArrayOf()
    private var loadMoreJob: Job? = null
    private lateinit var picturePagerAdapter: PicturePagerAdapter

    private lateinit var binding: ActivityPictureBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        primaryAction =
            when (savedInstanceState?.getBoolean(ARG_DOWNLOAD_PRIMARY)) {
                true -> WorkAction.Download
                false -> WorkAction.Bookmark
                null -> detailFabAction(appSettings.showQuickAction, appSettings.listTapAction)
            }
        super.onCreate(savedInstanceState)
        window.sharedElementEnterTransition?.let { configuredTransition ->
            val shareWorkAction = intent.getBooleanExtra(ARG_SHARE_WORK_ACTION, false)
            window.sharedElementEnterTransition =
                MaterialContainerTransform(this, true).apply {
                    duration = configuredTransition.duration
                    interpolator = configuredTransition.interpolator
                    pathMotion = MaterialArcMotion()
                    addTarget(if (shareWorkAction) R.id.work_action_fab else android.R.id.content)
                    // The detail page's primary button is flat; keep the morph into and out of it flat too.
                    if (shareWorkAction) isElevationShadowEnabled = false
                }
        }
        binding = ActivityPictureBinding.inflate(layoutInflater)
        setContentView(binding.root)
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
        val initialPosition = position.coerceIn(ids.indices)
        binding.viewpagePicture.currentItem = initialPosition
        binding.viewpagePicture.addOnPageChangeListener(
            object : ViewPager.SimpleOnPageChangeListener() {
                override fun onPageSelected(position: Int) {
                    loadMoreAtEnd()
                    preloadAdjacentWorks(position)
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
        preloadAdjacentWorks(initialPosition)
    }

    internal fun previewWork(id: Int): Illust? =
        IllustCacheRepo.get(id)?.takeIf {
            it.meta.isNotEmpty() && it.sanity <= intent.getIntExtra(ARG_MAX_SANITY, Int.MAX_VALUE) && BlockViewModel.canPreload(it)
        }

    private fun preloadAdjacentWorks(position: Int) {
        if (isFinishing || isDestroyed) return
        val quality = appSettings.imageQuality
        val glide = Glide.with(this)
        for (offset in intArrayOf(1, -1)) {
            val targetId = ids.getOrNull(position + offset) ?: continue
            val work = previewWork(targetId) ?: continue
            if (!work.isUgoira && Works.downloadedUri(work, 0) == null) {
                glide.downloadOnly().load(Works.qualityUrl(work.meta.first(), quality)).preload()
            }
        }
    }

    private fun loadMoreAtEnd() {
        if (loadMoreJob?.isActive == true || !shouldPrefetchMore(binding.viewpagePicture.currentItem, ids.size)) return
        val key = intent.getStringExtra(ARG_PAGER_KEY) ?: return
        val loadMore = PagerSessionRegistry.loadMore(key) ?: return
        loadMoreJob =
            lifecycleScope.launch {
                val updated = appendNewIds(ids, loadMore(ids.toSet()))
                if (updated.size != ids.size) {
                    ids = updated
                    picturePagerAdapter.submitIds(updated)
                    preloadAdjacentWorks(binding.viewpagePicture.currentItem)
                }
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putIntArray(ARG_ILLUSTIDLIST, ids)
        outState.putInt(ARG_POSITION, binding.viewpagePicture.currentItem)
        outState.putBoolean(ARG_DOWNLOAD_PRIMARY, primaryAction == WorkAction.Download)
        super.onSaveInstanceState(outState)
    }

    override fun applyContentInsets(content: View) {
        paintStatusBar(MaterialColors.getColor(content, MaterialR.attr.colorSurface))
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val safe =
                insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            content.updatePadding(left = safe.left, right = safe.right)
            insets.inset(safe.left, 0, safe.right, 0)
        }
        ViewCompat.requestApplyInsets(content)
    }
}

internal const val DETAIL_PAGER_PREFETCH_MARGIN = 5

internal fun shouldPrefetchMore(
    currentItem: Int,
    totalCount: Int,
    prefetchMargin: Int = DETAIL_PAGER_PREFETCH_MARGIN,
): Boolean = totalCount > 0 && currentItem >= (totalCount - 1 - prefetchMargin).coerceAtLeast(0)

internal fun appendNewIds(
    current: IntArray,
    additions: IntArray,
): IntArray {
    val known = current.toHashSet()
    return current + additions.filter { known.add(it) }.toIntArray()
}
