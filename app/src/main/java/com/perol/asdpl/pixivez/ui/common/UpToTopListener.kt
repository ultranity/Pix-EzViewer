package com.perol.asdpl.pixivez.ui.common

import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.tabs.TabLayout
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.LazyFragment

private const val SMOOTH_SCROLL_SNAP_THRESHOLD = 24
private const val SMOOTH_SCROLL_SNAP_POSITION = 12

internal fun FragmentManager.findPagerFragment(position: Int): Fragment? =
    findFragmentByTag("f$position") ?: fragments.getOrNull(position)

/**
 * Smoothly scrolls [this] list to top when close, or snaps nearby first when deep in the feed so
 * returning to top feels crisp without a multi-second crawl or a jarring instant teleport.
 */
internal fun RecyclerView.smartScrollToTop() {
    val firstVisible = firstVisibleAdapterPosition()
    if (firstVisible > SMOOTH_SCROLL_SNAP_THRESHOLD) {
        scrollToPosition(SMOOTH_SCROLL_SNAP_POSITION)
    }
    smoothScrollToPosition(0)
}

private fun RecyclerView.firstVisibleAdapterPosition(): Int =
    when (val manager = layoutManager) {
        is LinearLayoutManager -> manager.findFirstVisibleItemPosition()
        is StaggeredGridLayoutManager -> {
            val positions = manager.findFirstVisibleItemPositions(null)
            positions.filter { it != RecyclerView.NO_POSITION }.minOrNull() ?: 0
        }
        else -> 0
    }

class UpToTopListener(
    private val fragmentGetter: (position: Int) -> Fragment?,
    private val tabReselected: (tab: TabLayout.Tab) -> Unit = {},
    private val tabUnSelected: (tab: TabLayout.Tab) -> Unit = {},
    private val tabSelected: (tab: TabLayout.Tab) -> Unit = {},
) : TabLayout.OnTabSelectedListener {
    constructor(
        contextFragment: Fragment,
        tabReselected: (tab: TabLayout.Tab) -> Unit = {},
        tabUnSelected: (tab: TabLayout.Tab) -> Unit = {},
        tabSelected: (tab: TabLayout.Tab) -> Unit = {},
    ) : this(
        contextFragment.childFragmentManager,
        tabReselected,
        tabUnSelected,
        tabSelected,
    )

    constructor(
        fragmentManager: FragmentManager,
        tabReselected: (tab: TabLayout.Tab) -> Unit = {},
        tabUnSelected: (tab: TabLayout.Tab) -> Unit = {},
        tabSelected: (tab: TabLayout.Tab) -> Unit = {},
    ) : this(
        { fragmentManager.findPagerFragment(it) },
        tabReselected,
        tabUnSelected,
        tabSelected,
    )

    private var exitTime: Long = 0

    override fun onTabReselected(tab: TabLayout.Tab) {
        if ((System.currentTimeMillis() - exitTime) > 3000) {
            Toasty.show(R.string.back_to_the_top)
            exitTime = System.currentTimeMillis()
        } else {
            fragmentGetter(tab.position)
                ?.view
                ?.findViewById<RecyclerView>(R.id.recyclerview)
                ?.smartScrollToTop()
        }
        tabReselected(tab)
    }

    override fun onTabUnselected(tab: TabLayout.Tab) = tabUnSelected(tab)

    override fun onTabSelected(tab: TabLayout.Tab) = tabSelected(tab)
}

abstract class UpToTopFragment : LazyFragment() {
    open val fragmentGetter: (position: Int) -> Fragment? = {
        childFragmentManager.findPagerFragment(it)
    }

    var topTab: TabLayout.Tab? = null

    fun upToTop() {
        val tab = topTab ?: return
        fragmentGetter(tab.position)
            ?.view
            ?.findViewById<RecyclerView>(R.id.recyclerview)
            ?.smartScrollToTop()
    }
}
