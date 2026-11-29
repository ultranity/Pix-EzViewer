/*
 * MIT License
 *
 * Copyright (c) 2022 ultranity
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

package com.perol.asdpl.pixivez.core

import android.content.Context
import android.content.Intent
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.widget.Checkable
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.text.parseAsHtml
import androidx.lifecycle.ViewModel
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.KotlinUtil.Int
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.base.setScrollableView
import com.perol.asdpl.pixivez.databinding.DialogPicListFilterBinding
import com.perol.asdpl.pixivez.objects.KVData
import com.perol.asdpl.pixivez.services.PxEZApp
import kotlin.reflect.KMutableProperty0
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ADAPTER_TYPE {
    PIC_LIKE,
    PIC_USER_LIKE,
    PIC_BTN,
    PIC_USER_BTN,
}

class PicsFilter(tag: String) : KVData(tag) {
    init {
        kv.disableAutoCommit()
    }

    fun applyConfig() {
        kv.commit()
    }

    var adapterType by int("adapter_type", -1)
    var localSanity by int("max_sanity", 7)
    val maxSanity: Int
        get() = localSanity.coerceAtMost(PxEZApp.restrictSanity)
    var showBlocked by boolean("showBlocked", false)

    var showBookmarked by boolean("showBookmarked", true)
    var showNotBookmarked by boolean("showNotBookmarked", true)
    var showDownloaded by boolean("showDownloaded", true)
    var showNotDownloaded by boolean("showNotDownloaded", true)

    var showIllust by boolean("showIllust", true)
    var showManga by boolean("showManga", true)
    var showUgoira by boolean("showUgoira", true)

    var showFollowed by boolean("showFollowed", true)
    var showNotFollowed by boolean("showNotFollowed", true)

    var showAINone by boolean("showAINone", true)
    var showAIHalf by boolean("showAIHalf", true)
    var showAIFull by boolean("showAIFull", true)

    var showPrivate by boolean("showPrivate", true)
    var showPublic by boolean("showPublic", true)

    var blockTags: Set<String>? = null
    var blockUsers: Set<Int>? = null
}

class FilterViewModel : ViewModel() {
    var spanNum = 2
    lateinit var filter: PicsFilter
    var adapterType = ADAPTER_TYPE.PIC_USER_LIKE
    private val _filterState = MutableStateFlow(FilterState())
    val filterState: StateFlow<FilterState> = _filterState.asStateFlow()

    fun init(tag: String, isUserContent: Boolean) {
        if (::filter.isInitialized) return
        filter = PicsFilter(tag)
        if (!PxEZApp.instance.pre.getBoolean("r18on", false))
            filter.showPrivate = false
        if (filter.adapterType >= 0)
            adapterType = ADAPTER_TYPE.entries[filter.adapterType]
        else if (isUserContent)
            adapterType = ADAPTER_TYPE.PIC_LIKE
        publishFilter()
    }

    fun applyConfig() = filter.applyConfig()
    fun publishFilter() {
        _filterState.value = filter.toFilterState()
    }

    fun updateBlockTags(tags: Set<String>) { filter.blockTags = tags; publishFilter() }
    fun updateBlockUsers(users: Set<Int>) { filter.blockUsers = users; publishFilter() }
    fun updateBlocked(tags: Set<String>, users: Set<Int>) {
        filter.blockTags = tags
        filter.blockUsers = users
        publishFilter()
    }

    fun getAdapter() = when (adapterType) {
        ADAPTER_TYPE.PIC_BTN -> PicListBtnAdapter()
        ADAPTER_TYPE.PIC_USER_BTN -> PicListBtnUserAdapter()
        ADAPTER_TYPE.PIC_LIKE -> PicListXAdapter()
        ADAPTER_TYPE.PIC_USER_LIKE -> PicListXUserAdapter()
    }
}

private fun PicsFilter.toFilterState() = FilterState(
    maxSanity = maxSanity,
    restrictSanity = PxEZApp.restrictSanity,
    blockTags = blockTags.orEmpty().toSet(),
    blockUsers = blockUsers.orEmpty().toSet(),
    showBlocked = showBlocked,
    showPrivate = showPrivate,
    showPublic = showPublic,
    showBookmarked = showBookmarked,
    showNotBookmarked = showNotBookmarked,
    showDownloaded = showDownloaded,
    showNotDownloaded = showNotDownloaded,
    showIllust = showIllust,
    showManga = showManga,
    showUgoira = showUgoira,
    showFollowed = showFollowed,
    showNotFollowed = showNotFollowed,
    showAINone = showAINone,
    showAIHalf = showAIHalf,
    showAIFull = showAIFull,
)

fun showFilterDialog(
    context: Context,
    picListFragment: PicListFragment,
    filterModel: FilterViewModel,
    layoutInflater: LayoutInflater,
    layoutManager: StaggeredGridLayoutManager,
    onDownload: (() -> Unit)?
): AlertDialog {
    val propsMap = hashSetOf<Pair<Checkable, KMutableProperty0<Boolean>>>()
    fun pairBtnFilter(view: Checkable, props: KMutableProperty0<Boolean>) {
        propsMap.add(view to props)
        view.isChecked = props.get()
    }

    val dialog = DialogPicListFilterBinding.inflate(layoutInflater)
    dialog.apply {
        if (!PxEZApp.instance.pre.getBoolean("init_download_filter", false))
            toggleDownload.setOnClickListener {
                showFilterDownloadDialog(context)
            }
        if (PxEZApp.instance.pre.getBoolean("r18on", false)) {
            dialog.toggleRestrict.visibility = View.VISIBLE
        }
        val filter = filterModel.filter
        sliderSanity.valueTo = PxEZApp.restrictSanity.toFloat()
        sliderSanity.value = filter.maxSanity.toFloat()
        sliderSpan.value = layoutManager.spanCount.toFloat()
        //filterModel.spanNum.value!!.toFloat()
        pairBtnFilter(showBlocked, filter::showBlocked)

        pairBtnFilter(showBookmarked, filter::showBookmarked)
        pairBtnFilter(showNotBookmarked, filter::showNotBookmarked)

        pairBtnFilter(showDownloaded, filter::showDownloaded)
        pairBtnFilter(showNotDownloaded, filter::showNotDownloaded)

        pairBtnFilter(showFollowed, filter::showFollowed)
        pairBtnFilter(showNotFollowed, filter::showNotFollowed)

        pairBtnFilter(showIllust, filter::showIllust)
        pairBtnFilter(showManga, filter::showManga)
        pairBtnFilter(showUgoira, filter::showUgoira)

        pairBtnFilter(showAINone, filter::showAINone)
        pairBtnFilter(showAIHalf, filter::showAIHalf)
        pairBtnFilter(showAIFull, filter::showAIFull)

        pairBtnFilter(showPrivate, filter::showPrivate)
        pairBtnFilter(showPublic, filter::showPublic)
        listOf(
            hideUserImg,
            showUserImg
        )[filterModel.adapterType.ordinal % 2].isChecked = true
        listOf(
            hideSaveBtn,
            showSaveBtn
        )[filterModel.adapterType.ordinal / 2].isChecked = true
    }
    return MaterialDialogs(context).show {
        setScrollableView(dialog.root)
        confirmButton { _, _ ->
            var changed = false
            propsMap.forEach {
                if (it.first.isChecked != it.second.get()) {
                    it.second.set(it.first.isChecked)
                    changed = true
                }
            }
            if (filterModel.filter.localSanity != dialog.sliderSanity.value.toInt())
                changed = true
            filterModel.filter.localSanity = dialog.sliderSanity.value.toInt()
            val adapterVersion =
                ADAPTER_TYPE.entries[dialog.showSaveBtn.isChecked.Int() * 2 + dialog.showUserImg.isChecked.Int()]
            val span = dialog.sliderSpan.value.toInt()
            layoutManager.spanCount = if (span == 0) filterModel.spanNum else span
            if (filterModel.adapterType != adapterVersion) {
                filterModel.adapterType = adapterVersion
                filterModel.filter.adapterType = adapterVersion.ordinal
                picListFragment.configAdapter()
            }
            if (changed) filterModel.publishFilter()
            filterModel.applyConfig()
        }
        setNegativeButton(R.string.sort_by) { _, _ ->
            MaterialDialogs(context).show {
                setItems(
                    arrayOf(
                        context.getString(R.string.illustid),
                        context.getString(R.string.bookmark),
                        context.getString(R.string.view),
                        context.getString(R.string.view_comment),
                        context.getString(R.string.create_time)
                    )
                ) { _, index ->
                    picListFragment.sortBy(LocalSort.entries[index])
                }
            }
        }
        if (onDownload != null) {
            setNeutralButton(R.string.download) { _, _ -> onDownload() }
        }
    }
}

fun showFilterDownloadDialog(context: Context) = MaterialDialogs(context).show {
    PxEZApp.instance.pre.edit {
        putBoolean("init_download_filter", true)
    }
    setTitle(R.string.hide_downloaded)
    setMessage(context.getString(R.string.hide_downloaded_detail).parseAsHtml())
    onShow {
        it.findViewById<TextView>(android.R.id.message)!!.movementMethod = LinkMovementMethod.getInstance()
    }
    confirmButton(R.string.I_know)
    setNeutralButton(R.string.download) { _, _ ->
        val uri = context.getString(R.string.plink).toUri()
        val intent = Intent(Intent.ACTION_VIEW, uri)
        context.startActivity(intent)
    }
}
