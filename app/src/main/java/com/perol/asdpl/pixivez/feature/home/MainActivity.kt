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

package com.perol.asdpl.pixivez.feature.home

import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.MenuItem
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.widget.TooltipCompat
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.ViewGroupCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.behavior.HideViewOnScrollBehavior
import com.google.android.material.color.MaterialColors
import com.google.android.material.motion.MotionUtils
import com.google.android.material.navigation.NavigationBarView
import com.google.android.material.navigation.NavigationView
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.AppUpdater
import com.perol.asdpl.pixivez.app.CacheCleaner
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.app.open
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.systemAnimationsEnabled
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.databinding.AppMainBinding
import com.perol.asdpl.pixivez.databinding.NavHeaderMainBinding
import com.perol.asdpl.pixivez.databinding.NavHeaderRailBinding
import com.perol.asdpl.pixivez.feature.account.observeAccount
import com.perol.asdpl.pixivez.feature.account.showAccountLoading
import com.perol.asdpl.pixivez.feature.download.DownloadManagerActivity
import com.perol.asdpl.pixivez.feature.illust.list.ListSource
import com.perol.asdpl.pixivez.feature.novel.NovelMainViewPager
import com.perol.asdpl.pixivez.feature.novel.NovelRankFragment
import com.perol.asdpl.pixivez.feature.search.ImageSearchActivity
import com.perol.asdpl.pixivez.feature.search.SearchActivity
import com.perol.asdpl.pixivez.feature.search.SearchRouter
import com.perol.asdpl.pixivez.feature.search.clipboardTarget
import com.perol.asdpl.pixivez.feature.search.detectSearchClipboard
import com.perol.asdpl.pixivez.feature.settings.SettingsActivity
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.web.WebViewActivity
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.MEDIUM_SCREEN_WIDTH_SIZE
import com.perol.asdpl.pixivez.ui.common.SnackbarAnchor
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.UpToTopFragment
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.getInputField
import com.perol.asdpl.pixivez.ui.common.dialog.setInput
import com.perol.asdpl.pixivez.ui.common.smartScrollToTop
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import com.google.android.material.R as MaterialR

class MainActivity :
    RinkActivity(),
    NavigationView.OnNavigationItemSelectedListener,
    SnackbarAnchor {
    override fun snackbarAnchor(): View? = if (::binding.isInitialized) binding.mainBottomBar else null

    private var closeDrawerOnStop = false

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.nav_gallery -> {
                FragmentActivity.start(this, ListSource.WalkThrough.tag)
            }

            R.id.nav_browser -> {
                startActivity(
                    Intent(this, WebViewActivity::class.java)
                        .setAction("browser.start")
                        .putExtra("url", "https://www.pixiv.net/"),
                )
            }

            R.id.nav_novel_mode -> {
                appSettings.novelMode = !appSettings.novelMode
                switchMainMode()
                binding.drawerLayout.closeDrawer(GravityCompat.START, systemAnimationsEnabled())
                return true
            }

            R.id.nav_search_pic -> {
                startActivity(
                    Intent(
                        this,
                        ImageSearchActivity::class.java,
                    ).setAction("your.custom.action"),
                )
            }

            R.id.nav_cache_clean -> {
                clean()
                binding.drawerLayout.closeDrawer(GravityCompat.START, systemAnimationsEnabled())
                return true
            }

            R.id.nav_settings -> {
                val intent =
                    Intent(this, SettingsActivity::class.java).setAction("your.custom.action")
                startActivity(intent)
            }

            R.id.nav_theme -> {
                FragmentActivity.start(this, "Theme")
            }

            R.id.nav_history -> {
                FragmentActivity.start(this, "History")
            }

            R.id.nav_cache_repo -> {
                FragmentActivity.start(this, "Cache")
            }

            R.id.nav_progress -> {
                DownloadManagerActivity.start(this, DownloadManagerActivity.Tab.QUEUE)
            }

            R.id.nav_account -> {
                FragmentActivity.start(this, "Account")
            }

            R.id.nav_blocklist -> {
                FragmentActivity.start(this, "Block")
            }

            else -> return false
        }
        closeDrawerOnStop = true
        return true
    }

    override fun onStop() {
        super.onStop()
        if (closeDrawerOnStop) {
            binding.drawerLayout.closeDrawer(GravityCompat.START, false)
            closeDrawerOnStop = false
        }
    }

    private var exitTime = 0L

    private lateinit var binding: AppMainBinding
    private var displayedUser: UserEntity? = null
    private lateinit var navigation: NavigationBarView
    private val listBottomInset = MutableStateFlow(0)
    private var bottomBarVisible = true
    private var savedIllustPage: Int? = null
    private var savedNovelPage: Int? = null
    private var hasExplicitPagerState = false
    private var restoringLegacyViewState = false
    private val bottomBarBehavior =
        object : HideViewOnScrollBehavior<View>(HideViewOnScrollBehavior.EDGE_BOTTOM) {
            // Observe the active list directly, including flings and scroll-to-top without a gesture.
            override fun onStartNestedScroll(
                coordinatorLayout: CoordinatorLayout,
                child: View,
                directTargetChild: View,
                target: View,
                nestedScrollAxes: Int,
                type: Int,
            ) = false

            override fun slideIn(child: View) = slideIn(child, systemAnimationsEnabled())
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Restore the home fragments only after the account is available.
        val ready = AppDataRepo.accountState.value as? AccountState.Ready
        val state = if (ready != null) savedInstanceState else null
        savedIllustPage = state?.getInt(STATE_ILLUST_PAGE, -1)?.takeIf { it >= 0 }
        savedNovelPage = state?.getInt(STATE_NOVEL_PAGE, -1)?.takeIf { it >= 0 }
        hasExplicitPagerState = state?.getBoolean(STATE_HAS_PAGER_STATE, false) == true
        restoringLegacyViewState = state != null && !hasExplicitPagerState
        super.onCreate(state)
        if (ready != null) renderAccount(ready.user) else showAccountLoading()
        observeAccount(::renderAccount)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::binding.isInitialized) {
            outState.putBoolean(STATE_HAS_PAGER_STATE, true)
            val illustPage =
                if (binding.contentView.adapter != null) binding.contentView.currentItem else savedIllustPage
            val novelPage =
                if (binding.novelContentView.adapter != null) binding.novelContentView.currentItem else savedNovelPage
            illustPage?.let { outState.putInt(STATE_ILLUST_PAGE, it) }
            novelPage?.let { outState.putInt(STATE_NOVEL_PAGE, it) }
        }
        super.onSaveInstanceState(outState)
    }

    private fun renderAccount(user: UserEntity) {
        if (!::binding.isInitialized) {
            initializeContent()
        } else if (binding.root.parent == null) {
            setContentView(binding.root)
        }
        if (displayedUser !== user) {
            initNavDrawerHeader(NavHeaderMainBinding.bind(binding.navView.getHeaderView(0)), user)
            displayedUser = user
        }
    }

    private fun initializeContent() {
        if (::binding.isInitialized || isFinishing || isDestroyed) return
        binding = AppMainBinding.inflate(layoutInflater)
        ViewGroupCompat.installCompatInsetsDispatch(binding.root)
        setContentView(binding.root)
        onBackPressedDispatcher.addCallback(this) {
            if (binding.drawerLayout.isDrawerVisible(GravityCompat.START)) {
                binding.drawerLayout.closeDrawer(GravityCompat.START)
            } else if (System.currentTimeMillis() - exitTime > 2000) {
                Toasty.show(R.string.again_to_exit, Toast.LENGTH_LONG, context = applicationContext)
                exitTime = System.currentTimeMillis()
            } else {
                finish()
            }
        }
        val useRail = resources.configuration.screenWidthDp >= MEDIUM_SCREEN_WIDTH_SIZE
        binding.navRail.isVisible = useRail
        binding.mainBottomBar.isVisible = !useRail
        navigation = if (useRail) binding.navRail else binding.bottomNavigation
        if (useRail) {
            val header = NavHeaderRailBinding.bind(requireNotNull(binding.navRail.headerView))
            configureNavigationButtons(header.railOpenDrawer, header.railSearch)
        } else {
            binding.mainBottomBar.updateLayoutParams<CoordinatorLayout.LayoutParams> { behavior = bottomBarBehavior }
            configureNavigationButtons(binding.bottomOpenDrawer, binding.bottomSearch)
        }
        configureMainInsets()
        binding.navView.setNavigationItemSelectedListener(this)
        val novelMode = appSettings.novelMode
        binding.navView.menu.findItem(R.id.nav_novel_mode)?.setTitle(
            if (novelMode) R.string.switch_to_illust else R.string.switch_to_novel,
        )
        ensurePagerInitialized(activePager(), novel = novelMode)
        binding.contentView.isVisible = !novelMode
        binding.novelContentView.isVisible = novelMode
        navigation.setOnItemSelectedListener { item ->
            activePager().setCurrentItem(MainDestination.fromMenuItem(item.itemId).ordinal, systemAnimationsEnabled())
            true
        }
        navigation.setOnItemReselectedListener {
            showBottomNavigation()
            scrollActivePageToTop()
        }
        listOf(binding.contentView, binding.novelContentView).forEach { pager ->
            pager.registerOnPageChangeCallback(
                object : ViewPager2.OnPageChangeCallback() {
                    override fun onPageSelected(position: Int) {
                        if (pager === binding.novelContentView) {
                            savedNovelPage = position
                        } else {
                            savedIllustPage = position
                        }
                        if (pager === activePager()) {
                            checkDestination(position)
                            showBottomNavigation()
                        }
                    }
                },
            )
        }
        checkDestination(activePager().currentItem)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        if (::navigation.isInitialized) checkDestination(activePager().currentItem)
    }

    private fun checkDestination(position: Int) {
        // Check the item through the menu so a pager callback never starts another page change.
        navigation.menu.findItem(MainDestination.entries[position].menuId).isChecked = true
    }

    private fun ensurePagerInitialized(
        pager: ViewPager2,
        novel: Boolean,
    ) {
        if (pager.adapter != null) return
        pager.adapter = if (novel) NovelMainViewPager(this) else HelloMainViewPager(this)
        pager.offscreenPageLimit =
            if (appSettings.refreshTab) ViewPager2.OFFSCREEN_PAGE_LIMIT_DEFAULT else 3
        resolveInitialPagerPage(
            restoredPage = if (novel) savedNovelPage else savedIllustPage,
            hasExplicitPagerState = hasExplicitPagerState,
            restoringLegacyViewState = restoringLegacyViewState,
            firstPage = appSettings.firstPage,
        )?.let { pager.setCurrentItem(it, false) }
    }

    private fun scrollActivePageToTop() {
        val pager = activePager()
        val itemId = requireNotNull(pager.adapter).getItemId(pager.currentItem)
        // FragmentStateAdapter uses the stable item ID as the page fragment's tag.
        when (val page = supportFragmentManager.findFragmentByTag("f$itemId")) {
            is UpToTopFragment -> page.upToTop()
            is NovelRankFragment -> page.scrollToTop()
            else -> page?.view?.findViewById<RecyclerView>(R.id.recyclerview)?.smartScrollToTop()
        }
    }

    private fun configureNavigationButtons(
        drawer: View,
        search: View,
    ) {
        drawer.setOnClickListener { binding.drawerLayout.openDrawer(GravityCompat.START) }
        search.setOnClickListener { SearchActivity.start(this, search) }
        TooltipCompat.setTooltipText(drawer, drawer.contentDescription)
        TooltipCompat.setTooltipText(search, search.contentDescription)
    }

    private fun showBottomNavigation() {
        bottomBarVisible = true
        bottomBarBehavior.slideIn(binding.mainBottomBar)
    }

    internal fun bindMainList(
        list: RecyclerView,
        owner: LifecycleOwner,
        applyBottomInset: (Int) -> Unit,
    ) {
        list.clipToPadding = false
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                listBottomInset.collect(applyBottomInset)
            }
        }
        val useRail = binding.navRail.isVisible
        var owningPager: ViewPager2? = null

        fun isActiveList(): Boolean {
            if (!list.isShown) return false
            val pager =
                owningPager ?: generateSequence(list.parent) { it.parent }
                    .firstOrNull { it === binding.contentView || it === binding.novelContentView }
                    ?.let { it as ViewPager2 }
                    ?.also { owningPager = it }
            return pager === activePager()
        }

        // Scrolling hides the main chrome: the bottom bar on phones, the page's tab header beside the side rail.
        var headerVisible = true

        fun showChrome(visible: Boolean) {
            if (!useRail) {
                if (visible == bottomBarVisible) return
                bottomBarVisible = visible
                if (visible) {
                    bottomBarBehavior.slideIn(binding.mainBottomBar)
                } else {
                    bottomBarBehavior.slideOut(binding.mainBottomBar, systemAnimationsEnabled())
                }
            } else if (visible != headerVisible) {
                val header = list.pageHeader() ?: return
                headerVisible = visible
                header.makeCollapsible()
                header.setExpanded(visible, systemAnimationsEnabled())
            }
        }

        val listener =
            object : RecyclerView.OnScrollListener() {
                override fun onScrolled(
                    recyclerView: RecyclerView,
                    dx: Int,
                    dy: Int,
                ) {
                    if (!isActiveList()) return
                    mainChromeVisibility(dy, list.canScrollVertically(-1))?.let(::showChrome)
                }
            }
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (isActiveList()) showChrome(true)
                list.addOnScrollListener(listener)
                try {
                    awaitCancellation()
                } finally {
                    list.removeOnScrollListener(listener)
                }
            }
        }
    }

    override fun applyContentInsets(content: View) {
        if (!::binding.isInitialized || content !== binding.root) {
            super.applyContentInsets(content)
        }
    }

    private fun configureMainInsets() {
        val bar = binding.mainBottomBar
        val surface = MaterialColors.getColor(binding.mainChrome, MaterialR.attr.colorSurface)
        paintStatusBar(surface)
        bar.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val height = bottom - top
            if (height != oldBottom - oldTop) {
                bottomBarBehavior.setAdditionalHiddenOffset(bar, 0)
                listBottomInset.value = height
            }
        }
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainChrome) { view, insets ->
            val safe = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(left = safe.left, top = safe.top, right = safe.right)
            if (binding.navRail.isVisible) {
                binding.navRail.updatePadding(bottom = safe.bottom)
                listBottomInset.value = safe.bottom
            } else {
                bar.updatePadding(bottom = safe.bottom)
            }
            insets.inset(safe.left, safe.top, safe.right, safe.bottom)
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        if (appSettings.checkClipboard) {
            window.decorView.post {
                var item = detectSearchClipboard()?.text ?: return@post
                if (item == appSettings.lastClipboard) return@post
                MaterialDialogs(this).show {
                    setTitle(R.string.clipboard_detected)
                    setMessage(R.string.jumpto)
                    setInput {
                        editText!!.inputType = InputType.TYPE_CLASS_TEXT
                        editText!!.setText(item)
                    }
                    confirmButton { dialog, _ ->
                        item = getInputField(dialog).text.toString().trim()
                        if (item.isBlank()) return@confirmButton
                        val target = clipboardTarget(item)
                        if (target != null) {
                            target.open(this@MainActivity)
                        } else {
                            SearchRouter.startWordSearch(this@MainActivity, item, 1)
                        }
                    }
                    cancelButton()
                    setOnDismissListener { appSettings.lastClipboard = item }
                }
            }
        }
        if (AppUpdater.need_check_update) {
            AppUpdater.checkUpgrade(this)
        }
    }

    private fun initNavDrawerHeader(
        header: NavHeaderMainBinding,
        user: UserEntity,
    ) {
        Glide
            .with(header.imageView.context)
            .load(user.userimage)
            .circleCrop()
            .into(header.imageView)
        header.imageView.setOnClickListener {
            UserMActivity.start(this@MainActivity)
            closeDrawerOnStop = true
        }

        header.headtext.text = user.username
        header.textView.text = user.useremail
    }

    private fun clean() {
        MaterialDialogs(this).show {
            setMessage(getString(R.string.cache_clear_message))
            val context = applicationContext
            confirmButton { _, _ ->
                PxEZApp.instance.applicationScope.launch(Dispatchers.IO) {
                    CacheCleaner.clear(context)
                }
            }
        }
    }

    private fun activePager() = if (appSettings.novelMode) binding.novelContentView else binding.contentView

    private fun switchMainMode() {
        val targetIsNovel = appSettings.novelMode
        val oldPager = if (targetIsNovel) binding.contentView else binding.novelContentView
        val newPager = if (targetIsNovel) binding.novelContentView else binding.contentView
        if (oldPager.adapter != null) {
            if (targetIsNovel) savedIllustPage = oldPager.currentItem else savedNovelPage = oldPager.currentItem
        }
        ensurePagerInitialized(newPager, novel = targetIsNovel)
        oldPager.animate().cancel()
        newPager.animate().cancel()
        newPager.isVisible = true
        newPager.bringToFront()
        if (systemAnimationsEnabled()) {
            val duration = MotionUtils.resolveThemeDuration(this, MaterialR.attr.motionDurationShort4, 200).toLong()
            val easing = MotionUtils.resolveThemeInterpolator(this, MaterialR.attr.motionEasingStandardInterpolator, LinearInterpolator())
            newPager.alpha = 0f
            oldPager
                .animate()
                .alpha(0f)
                .setDuration(duration)
                .setInterpolator(easing)
                .withEndAction {
                    oldPager.isVisible = false
                    oldPager.alpha = 1f
                }
            newPager
                .animate()
                .alpha(1f)
                .setDuration(duration)
                .setInterpolator(easing)
                .start()
        } else {
            oldPager.isVisible = false
            oldPager.alpha = 1f
            newPager.alpha = 1f
        }
        binding.navView.menu.findItem(R.id.nav_novel_mode).setTitle(
            if (targetIsNovel) R.string.switch_to_illust else R.string.switch_to_novel,
        )
        checkDestination(newPager.currentItem)
        showBottomNavigation()
    }

    companion object {
        private const val STATE_HAS_PAGER_STATE = "main_has_pager_state"
        private const val STATE_ILLUST_PAGE = "main_illust_page"
        private const val STATE_NOVEL_PAGE = "main_novel_page"
    }
}

/** The main page's tab header (`page_header`) that contains [this] list, if any. */
private fun View.pageHeader(): AppBarLayout? =
    generateSequence(parent) { it.parent }
        .filterIsInstance<View>()
        .firstNotNullOfOrNull { it.findViewById<AppBarLayout>(R.id.page_header) }

private fun AppBarLayout.makeCollapsible() {
    getChildAt(0)?.updateLayoutParams<AppBarLayout.LayoutParams> {
        scrollFlags = AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL
    }
}

internal fun resolveInitialPagerPage(
    restoredPage: Int?,
    hasExplicitPagerState: Boolean,
    restoringLegacyViewState: Boolean,
    firstPage: Int,
): Int? =
    when {
        restoredPage != null -> restoredPage
        hasExplicitPagerState -> firstPage
        !restoringLegacyViewState -> firstPage
        else -> null
    }

internal fun mainChromeVisibility(
    dy: Int,
    canScrollUp: Boolean,
): Boolean? =
    when {
        !canScrollUp || dy < 0 -> true
        dy > 0 -> false
        else -> null
    }
