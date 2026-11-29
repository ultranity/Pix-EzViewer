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

package com.perol.asdpl.pixivez.feature.home.trend

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.databinding.FragmentHelloTrendingBinding
import com.perol.asdpl.pixivez.databinding.ViewTagsItemBinding
import com.perol.asdpl.pixivez.ui.common.UpToTopFragment
import com.perol.asdpl.pixivez.ui.common.UpToTopListener
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dpf
import com.perol.asdpl.pixivez.ui.common.linear
import com.perol.asdpl.pixivez.ui.common.view.NotCrossScrollableLinearLayoutManager

class HelloTrendingFragment : UpToTopFragment() {
    private val titles by lazy { resources.getStringArray(R.array.mode_list).toList() }
    private val restrictLevel by lazy {
        val restrict =
            (AppDataRepo.accountState.value as? AccountState.Ready)
                ?.user
                ?.x_restrict ?: 0
        if (!appSettings.adultContent or (restrict == 0)) {
            5
        } else if (restrict == 1) {
            1
        } else {
            0
        }
    }

    private lateinit var titleModels: List<RankingTag>
    private val adapter by lazy { RankingMAdapter(this, restrictLevel) }
    override val fragmentGetter: (Int) -> Fragment? = { adapter.fragments[it] }

    override fun loadData() {
        binding.viewpager.adapter = adapter

        // fix: 旋转后tab选择错误: viewpager.adapter设置后恢复正确的currentItem
        topTab = binding.tablayout.getTabAt(binding.viewpager.currentItem)
        binding.tablayout.selectTab(topTab)
        binding.tablayout.clearOnTabSelectedListeners()
        binding.tablayout.addOnTabSelectedListener(
            UpToTopListener(fragmentGetter) {
                binding.viewpager.setCurrentItem(it.tag as Int, false)
                topTab = it
            },
        )
        binding.imageviewRank.setOnClickListener {
            MaterialDialogs(requireActivity()).show {
                setTitle(R.string.sort_by)
                val tagAdapter = RankingTagAdapter(titleModels) { titleModels = it }
                setView(
                    RecyclerView(context).linear().apply {
                        adapter = tagAdapter
                        ItemTouchHelper(
                            object : ItemTouchHelper.SimpleCallback(
                                ItemTouchHelper.UP or ItemTouchHelper.DOWN,
                                0,
                            ) {
                                override fun onMove(
                                    recyclerView: RecyclerView,
                                    viewHolder: RecyclerView.ViewHolder,
                                    target: RecyclerView.ViewHolder,
                                ): Boolean = tagAdapter.move(viewHolder.bindingAdapterPosition, target.bindingAdapterPosition)

                                override fun onSwiped(
                                    viewHolder: RecyclerView.ViewHolder,
                                    direction: Int,
                                ) = Unit
                            },
                        ).attachToRecyclerView(this)
                    },
                )
                confirmButton { _, _ -> configTabs() }
            }
        }
        binding.imageviewRank
            .animate()
            .translationXBy(40.dpf)
            // .translationZBy(40.dpf)
            .setDuration(2000)
            .setListener(
                object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        binding.imageviewRank.text = ""
                        binding.imageviewRank.translationX = 0f
                    }
                },
            ).start()
    }

    private lateinit var TAG: String
    private lateinit var binding: FragmentHelloTrendingBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        binding = FragmentHelloTrendingBinding.inflate(inflater, container, false)
        savedInstanceState?.getIntArray("index")?.also {
            val selected = savedInstanceState.getBooleanArray("selected")
            titleModels =
                it.mapIndexed { position, index ->
                    RankingTag(titles[index], index, selected?.get(position) == true)
                }
        } ?: run {
            titleModels =
                titles.dropLast(restrictLevel).mapIndexed { i, it ->
                    RankingTag(it, i, isSelected = true)
                }
        }
        configTabs()
        // use custom layout manager to prevent nested scrolling
        (binding.viewpager.getChildAt(0) as RecyclerView).apply {
            // var m = binding.viewpager.javaClass.getDeclaredField("mAccessibilityProvider")
            // m.isAccessible = true
            // val mAccessibilityProvider = m.get(binding.viewpager)
            val mLayoutManager =
                NotCrossScrollableLinearLayoutManager(this.context, this, binding.viewpager)
            layoutManager = mLayoutManager
            var m = binding.viewpager.javaClass.getDeclaredField("mLayoutManager")
            m.isAccessible = true
            m.set(binding.viewpager, mLayoutManager)
            m = binding.viewpager.javaClass.getDeclaredField("mPageTransformerAdapter")
            m.isAccessible = true
            val s = m.get(binding.viewpager)
            m = s.javaClass.getDeclaredField("mLayoutManager")
            m.isAccessible = true
            m.set(s, mLayoutManager)
        }
        return binding.root
    }

    private fun configTabs() {
        binding.tablayout.removeAllTabs()
        for (i in titleModels) {
            val tab = binding.tablayout.newTab()
            tab.text = i.name
            tab.tag = i.index // important: mark tab position
            if (!i.isSelected) tab.view.visibility = View.GONE
            binding.tablayout.addTab(tab, false)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putIntArray("index", titleModels.map { it.index }.toIntArray())
        outState.putBooleanArray("selected", titleModels.map { it.isSelected }.toBooleanArray())
    }

    companion object {
        @JvmStatic
        fun newInstance(tag: String) =
            HelloTrendingFragment().apply {
                TAG = tag
            }
    }
}

internal data class RankingTag(
    val name: String,
    val index: Int,
    var isSelected: Boolean,
)

internal fun List<RankingTag>.moveTag(
    from: Int,
    to: Int,
): List<RankingTag> = toMutableList().apply { add(to, removeAt(from)) }

private class RankingTagAdapter(
    items: List<RankingTag>,
    private val onReorder: (List<RankingTag>) -> Unit,
) : ListAdapter<RankingTag, RankingTagAdapter.Holder>(Diff) {
    private var moveInProgress = false

    init {
        submitList(items)
    }

    class Holder(
        val binding: ViewTagsItemBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): Holder = Holder(ViewTagsItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(
        holder: Holder,
        position: Int,
    ) = with(holder.binding) {
        val item = getItem(position)
        textview.text = item.name
        checkBox.contentDescription = item.name
        checkBox.setOnCheckedChangeListener(null)
        checkBox.isChecked = item.isSelected
        checkBox.setOnCheckedChangeListener { _, checked -> item.isSelected = checked }
        root.setOnClickListener { checkBox.toggle() }
    }

    fun move(
        from: Int,
        to: Int,
    ): Boolean {
        // Positions still refer to the previous list until ListAdapter dispatches the diff.
        if (moveInProgress || from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) {
            return false
        }
        val reordered = currentList.moveTag(from, to)
        moveInProgress = true
        onReorder(reordered)
        submitList(reordered) { moveInProgress = false }
        return true
    }

    private object Diff : DiffUtil.ItemCallback<RankingTag>() {
        override fun areItemsTheSame(
            oldItem: RankingTag,
            newItem: RankingTag,
        ) = oldItem.index == newItem.index

        override fun areContentsTheSame(
            oldItem: RankingTag,
            newItem: RankingTag,
        ) = oldItem.name == newItem.name
    }
}
