package com.perol.asdpl.pixivez.feature.novel

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import androidx.viewpager2.adapter.FragmentStateAdapter

// 小说独立模式首页三件套,与 HelloMainViewPager 三 tab 一一对应:
// 推荐(novel/recommended)/ 排行(mode 可切)/ 动态(novel/follow)
class NovelMainViewPager(
    activity: FragmentActivity,
) : FragmentStateAdapter(activity) {
    override fun getItemCount(): Int = 3

    override fun getItemId(position: Int): Long = position.toLong() + 100

    override fun containsItem(itemId: Long): Boolean = itemId in 100L..102L

    override fun createFragment(position: Int): Fragment =
        when (position) {
            0 -> NovelListFragment.newInstance(NOVEL_TAG.Recommend)
            1 -> NovelRankFragment.newInstance()
            else -> NovelListFragment.newInstance(NOVEL_TAG.Follow)
        }
}
