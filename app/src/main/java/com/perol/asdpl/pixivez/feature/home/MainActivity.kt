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

import android.animation.ValueAnimator
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.postDelayed
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.drawerlayout.widget.DrawerLayout
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import com.bumptech.glide.Glide
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.color.MaterialColors
import com.google.android.material.navigation.NavigationView
import com.google.android.material.tabs.TabLayout
import com.google.android.material.tabs.TabLayoutMediator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.AppUpdater
import com.perol.asdpl.pixivez.app.CacheCleaner
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.databinding.AppMainBinding
import com.perol.asdpl.pixivez.databinding.NavHeaderMainBinding
import com.perol.asdpl.pixivez.feature.account.observeAccount
import com.perol.asdpl.pixivez.feature.account.showAccountLoading
import com.perol.asdpl.pixivez.feature.download.DownloadManagerActivity
import com.perol.asdpl.pixivez.feature.download.ImgManagerActivity
import com.perol.asdpl.pixivez.feature.home.HelloMainViewPager
import com.perol.asdpl.pixivez.feature.illust.PictureActivity
import com.perol.asdpl.pixivez.feature.illust.list.ListSource
import com.perol.asdpl.pixivez.feature.novel.NovelMainViewPager
import com.perol.asdpl.pixivez.feature.search.SaucenaoActivity
import com.perol.asdpl.pixivez.feature.search.SearchActivity
import com.perol.asdpl.pixivez.feature.search.SearchRouter
import com.perol.asdpl.pixivez.feature.settings.SettingsActivity
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.feature.user.UserMActivity
import com.perol.asdpl.pixivez.feature.web.WebViewActivity
import com.perol.asdpl.pixivez.ui.common.FragmentActivity
import com.perol.asdpl.pixivez.ui.common.LARGE_SCREEN_WIDTH_SIZE
import com.perol.asdpl.pixivez.ui.common.MEDIUM_SCREEN_WIDTH_SIZE
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.UpToTopFragment
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.dialog.getInputField
import com.perol.asdpl.pixivez.ui.common.dialog.setInput
import com.perol.asdpl.pixivez.ui.common.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity :
    RinkActivity(),
    NavigationView.OnNavigationItemSelectedListener {
    /** ref: AdaptiveUtil in Material catalog
     * Updates the visibility of the main navigation view components according to screen size.
     *
     *
     * The small screen layout should have a bottom navigation and optionally a fab. The medium
     * layout should have a navigation rail with a fab, and the large layout should have a navigation
     * drawer with an extended fab.
     */
    private fun updateNavigationViewLayout() {
        // val fab: FloatingActionButton? = null
        // val navFab: ExtendedFloatingActionButton? = null
        val screenWidthDp = resources.configuration.screenWidthDp
        if (screenWidthDp < MEDIUM_SCREEN_WIDTH_SIZE) {
            // Small screen
            binding.navToolbar.visibility = View.VISIBLE
            binding.navRail.visibility = View.GONE
            binding.navDrawer.visibility = View.GONE
            val useBottomBar = appSettings.bottomAppBar
            if (useBottomBar) {
                hideTopToolbar()
                binding.navToolbar.removeAllViews()
                binding.bottomToolbar.addView(binding.tablayout)
                binding.bottomToolbar.visibility = View.VISIBLE
                setSupportActionBar(binding.bottomToolbar)
            } else {
                setSupportActionBar(binding.navToolbar)
            }
            binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            ActionBarDrawerToggle(
                this,
                binding.drawerLayout,
                if (useBottomBar) binding.bottomToolbar else binding.navToolbar,
                R.string.menu,
                R.string.menu,
            ).apply {
                setHomeAsUpIndicator(R.drawable.ic_action_logo)
                isDrawerIndicatorEnabled = true
                setToolbarNavigationClickListener {
                    binding.drawerLayout.openDrawer(GravityCompat.START)
                }
                binding.drawerLayout.addDrawerListener(this)
                syncState()
            }
        } else { // if (screenWidth < LARGE_SCREEN_WIDTH_SIZE) {
            // Medium screen
            // fab?.visibility = View.GONE
            // navFab?.shrink()
            hideTopToolbar()
            binding.navRail.visibility = View.VISIBLE
            binding.navDrawer.visibility = View.GONE
            // binding.navRail.setOnItemReselectedListener {
            // }
            binding.navRail.setOnItemSelectedListener {
                onOptionsItemSelected(it)
            }
            // Set navigation menu button to show modal navigation drawer.
            binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
            binding.navRail.headerView!!
                .findViewById<ImageView>(R.id.nav_button)
                .setOnClickListener { binding.drawerLayout.openDrawer(binding.navView) }

            val navRailWidth = 64.dp
            if (screenWidthDp < LARGE_SCREEN_WIDTH_SIZE) {
                binding.navRail.layoutParams.width = navRailWidth
            }
        }
    }

    private fun hideTopToolbar() {
        // AppBarLayout still measures and paints the status bar inset with a zero-height child.
        binding.navToolbar.visibility = View.INVISIBLE
        binding.navToolbar.minimumHeight = 0
        binding.navToolbar.updateLayoutParams<AppBarLayout.LayoutParams> {
            height = 0
            scrollFlags = 0
        }
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        // Handle navigation view item clicks here.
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
            }

            R.id.nav_search_pic -> {
                startActivity(
                    Intent(
                        this,
                        SaucenaoActivity::class.java,
                    ).setAction("your.custom.action"),
                )
            }

            R.id.nav_cache_clean -> {
                clean()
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

            R.id.nav_rename -> {
                startActivity(
                    Intent(
                        this,
                        ImgManagerActivity::class.java,
                    ).setAction("ImgMgr.start"),
                )
            }

            R.id.nav_progress -> {
                DownloadManagerActivity.start(this)
            }

            R.id.nav_account -> {
                FragmentActivity.start(this, "Account")
            }

            R.id.nav_blocklist -> {
                FragmentActivity.start(this, "Block")
            }
        }
        findViewById<DrawerLayout>(R.id.drawer_layout).close()
        // binding.drawerLayout.closeDrawer(GravityCompat.START)
        return true
    }

    private var tabTime = 0L
    private var exitTime = 0L

    private lateinit var binding: AppMainBinding
    private var displayedUser: UserEntity? = null
    private lateinit var illustTabs: TabLayoutMediator
    private lateinit var novelTabs: TabLayoutMediator

    override fun onCreate(savedInstanceState: Bundle?) {
        // Restore the home fragments only after the account is available.
        val ready = AppDataRepo.accountState.value as? AccountState.Ready
        super.onCreate(if (ready != null) savedInstanceState else null)
        if (ready != null) renderAccount(ready.user) else showAccountLoading()
        observeAccount(::renderAccount)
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
        updateNavigationViewLayout()
        ViewCompat.requestApplyInsets(binding.drawerLayout)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.navView.setNavigationItemSelectedListener(this)
        val novelMode = appSettings.novelMode
        binding.navView.menu.findItem(R.id.nav_novel_mode)?.setTitle(
            if (novelMode) R.string.switch_to_illust else R.string.switch_to_novel,
        )
        binding.contentView.adapter = HelloMainViewPager(this)
        binding.novelContentView.adapter = NovelMainViewPager(this)
        val offscreenPageLimit =
            if (appSettings.refreshTab) ViewPager2.OFFSCREEN_PAGE_LIMIT_DEFAULT else 3
        binding.contentView.offscreenPageLimit = offscreenPageLimit
        binding.novelContentView.offscreenPageLimit = offscreenPageLimit
        illustTabs = tabMediator(binding.contentView)
        novelTabs = tabMediator(binding.novelContentView)
        binding.contentView.setCurrentItem(appSettings.firstPage, false)
        binding.novelContentView.setCurrentItem(appSettings.firstPage, false)
        binding.contentView.isVisible = !novelMode
        binding.novelContentView.isVisible = novelMode
        (if (novelMode) novelTabs else illustTabs).attach()
        if (binding.navRail.isVisible) {
            binding.navRail.menu[activePager().currentItem].isChecked = true
        }
        binding.tablayout.addOnTabSelectedListener(
            object :
                TabLayout.OnTabSelectedListener {
                override fun onTabReselected(tab: TabLayout.Tab?) {
                    if (tab == null) return
                    val now = SystemClock.elapsedRealtime()
                    if (tabTime == 0L || now - tabTime > 3000) {
                        Toasty.show(R.string.back_to_the_top, context = this@MainActivity)
                        tabTime = now
                    } else {
                        tabTime = 0L
                        val itemId = activePager().adapter!!.getItemId(tab.position)
                        // FragmentStateAdapter adds page fragments with an f-prefixed stable item ID.
                        when (val f = supportFragmentManager.findFragmentByTag("f$itemId")) {
                            is UpToTopFragment -> f.upToTop()
                            else ->
                                f
                                    ?.view
                                    ?.findViewById<RecyclerView>(R.id.recyclerview)
                                    ?.scrollToPosition(0)
                        }
                    }
                }

                override fun onTabUnselected(tab: TabLayout.Tab?) {}

                override fun onTabSelected(tab: TabLayout.Tab) {
                    tabTime = 0L
                    if (binding.navRail.isVisible) {
                        binding.navRail.menu[tab.position].isChecked = true
                    }
                }
            },
        )
    }

    override fun applyContentInsets(content: View) {
        if (!::binding.isInitialized) {
            super.applyContentInsets(content)
            return
        }
        var systemBottom = 0
        val toolbar = binding.bottomToolbar
        val updateBottomPadding = {
            val toolbarHeight = if (toolbar.isVisible && toolbar.behavior.isScrolledUp) toolbar.height else 0
            binding.contentView.updatePadding(bottom = maxOf(systemBottom, toolbarHeight))
            binding.novelContentView.updatePadding(bottom = maxOf(systemBottom, toolbarHeight))
        }
        toolbar.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateBottomPadding() }
        toolbar.behavior.addOnScrollStateChangedListener { _, _ -> updateBottomPadding() }
        binding.contentView.clipToPadding = false
        binding.novelContentView.clipToPadding = false
        paintStatusBar(binding.appBarLayout)
        WindowCompat.getInsetsController(window, content).isAppearanceLightStatusBars =
            MaterialColors.isColorLight(ThemeUtil.getColorPrimary(this))
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val safe =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            systemBottom = safe.bottom
            binding.navContainer.updatePadding(
                left = safe.left,
                right = safe.right,
            )
            binding.appBarLayout.updatePadding(left = safe.left, right = safe.right)
            binding.navView.updatePadding(left = safe.left, right = safe.right)
            updateBottomPadding()
            insets
        }
        ViewCompat.requestApplyInsets(content)
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        // if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S)
        if (appSettings.checkClipboard) {
            this.window.decorView.post(
                Runnable {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    if (!clipboard.hasPrimaryClip()) return@Runnable
                    val clipData = clipboard.primaryClip
                    if (null != clipData && clipData.itemCount > 0) {
                        // for (item in 0 until clipData.itemCount){
                        //    val content = item.text.toString()
                        // }
                        // clipboard.addPrimaryClipChangedListener {
                        val text = clipData.getItemAt(0)?.text ?: return@Runnable
                        if (text.length > 200) return@Runnable // prevent issues 85
                        var item =
                            Regex("""\d{7,9}""")
                                .find(text)
                                ?.value ?: Regex(getString(R.string.check_clipboard_policy))
                                .find(text)
                                ?.groupValues
                                ?.last()
                                ?.trim()
                                ?: return@Runnable

                        if (item == appSettings.lastClipboard) {
                            return@Runnable
                        }
                        MaterialDialogs(this).show {
                            setTitle(R.string.clipboard_detected)
                            setMessage(R.string.jumpto)
                            setInput {
                                editText!!.inputType = InputType.TYPE_CLASS_TEXT
                                editText!!.setText(item)
                            }
                            confirmButton { dialog, _ ->
                                item = getInputField(dialog).text.toString()
                                if (item.isBlank()) {
                                    return@confirmButton
                                }
                                if ((item).toIntOrNull() != null) {
                                    PictureActivity.start(this@MainActivity, item.toInt())
                                } else {
                                    SearchRouter.startWordSearch(this@MainActivity, item, 1)
                                }
                            }
                            cancelButton()
                            setOnDismissListener {
                                appSettings.lastClipboard = item
                            }
                        }
                        // }
                    }
                },
            )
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
            binding.drawerLayout.close()
        }

        header.headtext.text = user.username
        header.textView.text = user.useremail
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_search, menu)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        when (item.itemId) {
            R.id.nav_main -> {
                binding.tablayout.selectTab(binding.tablayout.getTabAt(0)!!)
                true
            }

            R.id.nav_trend -> {
                binding.tablayout.selectTab(binding.tablayout.getTabAt(1)!!)
                true
            }

            R.id.nav_follow -> {
                binding.tablayout.selectTab(binding.tablayout.getTabAt(2)!!)
                true
            }

            R.id.action_search -> {
                if (binding.navRail.isVisible) {
                    // action_search selection in navRail should be reset
                    binding.navRail.postDelayed(500) {
                        // after onOptionsItemSelected
                        binding.navRail.menu[binding.tablayout.selectedTabPosition].isChecked = true
                    }
                }
                SearchActivity.start(this)
                true
            }

            else -> super.onOptionsItemSelected(item)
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

    private fun tabMediator(pager: ViewPager2) =
        TabLayoutMediator(binding.tablayout, pager) { tab, position ->
            tab.setIcon(
                when (position) {
                    0 -> R.drawable.ic_action_home
                    1 -> R.drawable.ic_action_rank
                    else -> R.drawable.ic_action_user
                },
            )
        }

    private fun activePager() = if (appSettings.novelMode) binding.novelContentView else binding.contentView

    private fun switchMainMode() {
        val targetIsNovel = appSettings.novelMode
        val oldPager = if (targetIsNovel) binding.contentView else binding.novelContentView
        val newPager = if (targetIsNovel) binding.novelContentView else binding.contentView
        val oldTabs = if (targetIsNovel) illustTabs else novelTabs
        val newTabs = if (targetIsNovel) novelTabs else illustTabs
        oldTabs.detach()
        newTabs.attach()
        oldPager.animate().cancel()
        newPager.animate().cancel()
        newPager.isVisible = true
        newPager.bringToFront()
        val animationsEnabled =
            appSettings.animation && (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || ValueAnimator.areAnimatorsEnabled())
        if (animationsEnabled) {
            val easing = FastOutSlowInInterpolator()
            newPager.alpha = 0f
            oldPager.animate().alpha(0f).setDuration(180).setInterpolator(easing).withEndAction {
                oldPager.isVisible = false
                oldPager.alpha = 1f
            }
            newPager
                .animate()
                .alpha(1f)
                .setDuration(180)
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
        if (binding.navRail.isVisible) {
            binding.navRail.menu[activePager().currentItem].isChecked = true
        }
    }
}
