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

package com.perol.asdpl.pixivez.ui

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Environment
import android.text.InputType
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.ImageView
import androidx.activity.addCallback
import androidx.appcompat.app.ActionBarDrawerToggle
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.view.GravityCompat
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.postDelayed
import androidx.drawerlayout.widget.DrawerLayout
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.withStarted
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.google.android.material.navigation.NavigationView
import com.google.android.material.tabs.TabLayout
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.MaterialDialogs
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.base.getInputField
import com.perol.asdpl.pixivez.base.setInput
import com.perol.asdpl.pixivez.core.TAG_TYPE
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.databinding.AppMainBinding
import com.perol.asdpl.pixivez.databinding.NavHeaderMainBinding
import com.perol.asdpl.pixivez.objects.LARGE_SCREEN_WIDTH_SIZE
import com.perol.asdpl.pixivez.objects.MEDIUM_SCREEN_WIDTH_SIZE
import com.perol.asdpl.pixivez.objects.Storage
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.objects.UpToTopFragment
import com.perol.asdpl.pixivez.networks.RefreshEvent
import com.perol.asdpl.pixivez.networks.RefreshToken
import com.perol.asdpl.pixivez.objects.dp
import com.perol.asdpl.pixivez.objects.screenWidthDp
import com.perol.asdpl.pixivez.services.AppUpdater
import com.perol.asdpl.pixivez.services.PxEZApp
import com.perol.asdpl.pixivez.ui.account.LoginActivity
import com.perol.asdpl.pixivez.ui.home.HelloMainViewPager
import com.perol.asdpl.pixivez.ui.manager.DownloadManagerActivity
import com.perol.asdpl.pixivez.ui.novel.NovelMainViewPager
import com.perol.asdpl.pixivez.ui.manager.ImgManagerActivity
import com.perol.asdpl.pixivez.ui.pic.PictureActivity
import com.perol.asdpl.pixivez.ui.search.SearchActivity
import com.perol.asdpl.pixivez.ui.search.SearchRouter
import com.perol.asdpl.pixivez.ui.settings.SaucenaoActivity
import com.perol.asdpl.pixivez.ui.settings.SettingsActivity
import com.perol.asdpl.pixivez.ui.user.UserMActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File


class MainActivity : RinkActivity(), NavigationView.OnNavigationItemSelectedListener {

    /** ref: AdaptiveUtil in Material catalog
     * Updates the visibility of the main navigation view components according to screen size.
     *
     *
     * The small screen layout should have a bottom navigation and optionally a fab. The medium
     * layout should have a navigation rail with a fab, and the large layout should have a navigation
     * drawer with an extended fab.
     */
    private fun updateNavigationViewLayout() {
        // binding.contentView.fitsSystemWindows = true
        // val fab: FloatingActionButton? = null
        // val navFab: ExtendedFloatingActionButton? = null
        val screenWidthDp = screenWidthDp()
        if (screenWidthDp < MEDIUM_SCREEN_WIDTH_SIZE) {
            // Small screen
            binding.navToolbar.visibility = View.VISIBLE
            binding.navRail.visibility = View.GONE
            binding.navDrawer.visibility = View.GONE
            val useBottomBar = PxEZApp.instance.pre.getBoolean("bottomAppbar", true)
            if (useBottomBar) {
                binding.appBarLayout.visibility = View.GONE
                binding.navToolbar.removeAllViews()
                binding.bottomToolbar.addView(binding.tablayout)
                binding.bottomToolbar.visibility = View.VISIBLE
                binding.navContainer.fitsSystemWindows = true

                /* // mannual fitsystemwindows
                 val decorView = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    window.decorView.rootWindowInsets.systemWindowInsetTop
                } else { 20.dp }
                binding.contentView.setPadding(0, 30.dp, 0, 0)*/

                setSupportActionBar(binding.bottomToolbar)
            } else {
                binding.appBarLayout.visibility = View.VISIBLE
                binding.appBarLayout.fitsSystemWindows = true
                setSupportActionBar(binding.navToolbar)
                //binding.navContainer.fitsSystemWindows = false
            }
            binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            ActionBarDrawerToggle(
                this, binding.drawerLayout,
                if (useBottomBar) binding.bottomToolbar else binding.navToolbar,
                R.string.menu, R.string.menu
            ).apply {
                setHomeAsUpIndicator(R.drawable.ic_action_logo)
                isDrawerIndicatorEnabled = true
                setToolbarNavigationClickListener {
                    binding.drawerLayout.openDrawer(GravityCompat.START)
                }
                binding.drawerLayout.addDrawerListener(this)
                syncState()
            }
        } else { //if (screenWidth < LARGE_SCREEN_WIDTH_SIZE) {
            // Medium screen
            //fab?.visibility = View.GONE
            //navFab?.shrink()
            binding.navToolbar.visibility = View.GONE
            binding.navRail.visibility = View.VISIBLE
            binding.navDrawer.visibility = View.GONE
            //binding.navRail.setOnItemReselectedListener {
            //}
            binding.navRail.setOnItemSelectedListener {
                onOptionsItemSelected(it)
            }
            // Set navigation menu button to show modal navigation drawer.
            binding.drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
            binding.navRail.headerView!!.findViewById<ImageView>(R.id.nav_button)
                .setOnClickListener { binding.drawerLayout.openDrawer(binding.navView) }

            binding.navContainer.fitsSystemWindows = true
            val navRailWidth = 64.dp
            /* //custom padding to navRail when not constrained
            binding.contentView.layoutParams.width = screenWidthPx() - navRailWidth
            binding.contentView.setPadding(navRailWidth, 0, 0, 0)
            binding.contentView.setPadding(0, 28.dp, 0, 0)
            binding.contentView.translationX = navRailWidth.toFloat()*/
            if (screenWidthDp < LARGE_SCREEN_WIDTH_SIZE) {
                binding.navRail.layoutParams.width = navRailWidth
            }
        }/* else {
            // Large screen
            fab?.visibility = View.GONE
            navFab?.extend()
            binding.navToolBar.visibility = View.GONE
            binding.navRail.visibility = View.GONE
            binding.navDrawer?.visibility = View.VISIBLE
        }*/
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        // Handle navigation view item clicks here.
        when (item.itemId) {
            R.id.nav_gallery -> {
                FragmentActivity.start(this, TAG_TYPE.WalkThrough.name)
            }

            R.id.nav_browser -> {
                startActivity(
                    Intent(this, WebViewActivity::class.java)
                        .setAction("browser.start")
                        .putExtra("url", "https://www.pixiv.net/")
                )
            }

            R.id.nav_novel_mode -> {
                val cur = PxEZApp.instance.pre.getString("main_mode", "illust")
                PxEZApp.instance.pre.edit {
                    putString("main_mode", if (cur == "novel") "illust" else "novel")
                }
                // 模式切换必须全新实例:recreate() 的 savedInstanceState 会让
                // FragmentPagerAdapter 按 tag 复用旧模式 fragment(两模式 tag 相同)
                finish()
                startActivity(Intent(this, MainActivity::class.java))
                overridePendingTransition(0, 0)
            }

            R.id.nav_search_pic -> {
                startActivity(
                    Intent(
                        this,
                        SaucenaoActivity::class.java
                    ).setAction("your.custom.action")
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
                        ImgManagerActivity::class.java
                    ).setAction("ImgMgr.start")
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
        //binding.drawerLayout.closeDrawer(GravityCompat.START)
        return true
    }

    private var tabTime = 0L
    private var exitTime = 0L

    private lateinit var binding: AppMainBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        // Cold process restoration must not instantiate account-dependent fragments before
        // the local account is loaded. Rebuild the home tabs after that read; warm recreation
        // retains the normal FragmentManager state.
        val accountReady = AppDataRepo.userInited()
        super.onCreate(if (accountReady) savedInstanceState else null)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                RefreshToken.getInstance().events.collect { event ->
                    when (event) {
                        RefreshEvent.LoginRequired -> {
                            RefreshToken.getInstance().acknowledgeLoginRequired()
                            Toasty.warning(this@MainActivity, R.string.login_expired)
                            startActivity(Intent(this@MainActivity, LoginActivity::class.java)
                                .setAction("login.try"))
                            finish()
                        }
                    }
                }
            }
        }
        if (accountReady) {
            initializeContent()
        } else {
            val progress = android.widget.ProgressBar(this).apply {
                contentDescription = getString(R.string.loading)
            }
            setContentView(android.widget.FrameLayout(this).apply {
                addView(progress, android.widget.FrameLayout.LayoutParams(
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                    android.view.Gravity.CENTER,
                ))
            })
            awaitLocalUserAndInitialize()
        }
    }

    private fun awaitLocalUserAndInitialize(retry: Boolean = false) {
        lifecycleScope.launch {
            val result = if (retry) {
                PxEZApp.instance.retryLocalUserInitialization().await()
            } else {
                PxEZApp.instance.awaitLocalUserInitialization().await()
            }
            lifecycle.withStarted {
                if (isFinishing || isDestroyed) return@withStarted
                result.fold(
                    onSuccess = { user ->
                        if (user == null) {
                            startActivity(Intent(this@MainActivity, LoginActivity::class.java)
                                .setAction("login.try"))
                            finish()
                        } else {
                            initializeContent()
                        }
                    },
                    onFailure = ::showLocalInitializationError,
                )
            }
        }
    }

    private fun showLocalInitializationError(error: Throwable) {
        if (isFinishing || isDestroyed) return
        android.util.Log.e("MainActivity", "Local account initialization failed", error)
        MaterialDialogs(this).show {
            setTitle(R.string.local_account_load_failed)
            setPositiveButton(R.string.retry) { _, _ -> awaitLocalUserAndInitialize(retry = true) }
            setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
            setOnCancelListener { finish() }
        }
    }

    private fun initializeContent() {
        if (::binding.isInitialized || isFinishing || isDestroyed) return
        // a SAF folder carries its own grant; only the legacy path needs storage permissions
        if (!Storage.isSaf) {
            checkAndRequestPermissions(
                arrayListOf(
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE
                )
            )
        }
        onBackPressedDispatcher.addCallback {
            if (binding.drawerLayout.isDrawerOpen(GravityCompat.START)) {
                binding.drawerLayout.closeDrawer(GravityCompat.START)
                return@addCallback
            }

            if ((System.currentTimeMillis() - exitTime) > 2000) {
                Toasty.warning(applicationContext, R.string.again_to_exit)
                exitTime = System.currentTimeMillis()
            } else {
                finish()
            }
        }
        binding = AppMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        updateNavigationViewLayout()
        supportActionBar?.setDisplayShowTitleEnabled(false)
        binding.navView.setNavigationItemSelectedListener(this)
        //initView()
        binding.tablayout.setupWithViewPager(binding.contentView)
        // 首页模式:插画 / 小说,由抽屉切换、经 recreate() 重新装配
        val novelMode = PxEZApp.instance.pre.getString("main_mode", "illust") == "novel"
        binding.navView.menu.findItem(R.id.nav_novel_mode)?.setTitle(
            if (novelMode) R.string.switch_to_illust else R.string.switch_to_novel
        )
        binding.contentView.adapter =
            if (novelMode) NovelMainViewPager(supportFragmentManager)
            else HelloMainViewPager(supportFragmentManager)

        binding.contentView.offscreenPageLimit =
            if (PxEZApp.instance.pre.getBoolean("refreshTab", false)) 0 else 3

        val position = PxEZApp.instance.pre.getString("firstpage", "0")?.toInt() ?: 0
        binding.tablayout.selectTab(binding.tablayout.getTabAt(position)!!)
        binding.tablayout.addOnTabSelectedListener(object :
            TabLayout.OnTabSelectedListener {
            override fun onTabReselected(tab: TabLayout.Tab?) {
                // fetch the fragment and scroll to top
                if (tab == null) return
                if ((System.currentTimeMillis() - tabTime) > 3000) {
                    Toasty.normal(this@MainActivity, R.string.back_to_the_top)
                    tabTime = System.currentTimeMillis()
                } else {
                    // 小说模式的 tab fragment 不在 UpToTopFragment 体系内,
                    // 安全分派:非 UpToTop 的直接找列表回顶(同 UpToTopListener 做法)
                    when (val f = supportFragmentManager.fragments.getOrNull(tab.position)) {
                        is UpToTopFragment -> f.upToTop()
                        else -> f?.view?.findViewById<RecyclerView>(R.id.recyclerview)
                            ?.scrollToPosition(0)
                    }
                }
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) {}

            override fun onTabSelected(tab: TabLayout.Tab) {
                if (binding.navRail.isVisible) {
                    binding.navRail.selectedItemId = binding.navRail.menu[tab.position].itemId
                }
            }
        })
        initNavDrawerHeader(
            NavHeaderMainBinding.bind(binding.navView.getHeaderView(0)),
            AppDataRepo.currentUser
        )
        // reset icon after setupWithViewPager 清空所有tab
        for (i in 0..2) {
            val tabItem = binding.tablayout.getTabAt(i)!!
            tabItem.icon = when (i) {
                0 -> ContextCompat.getDrawable(this, R.drawable.ic_action_home)
                1 -> ContextCompat.getDrawable(this, R.drawable.ic_action_rank)
                else -> ContextCompat.getDrawable(this, R.drawable.ic_action_user)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        //if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S)
        if (PxEZApp.instance.pre.getBoolean("check_clipboard", false))
            this.window.decorView.post(Runnable {
                val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                if (!clipboard.hasPrimaryClip()) return@Runnable
                val clipData = clipboard.primaryClip
                if (null != clipData && clipData.itemCount > 0) {
                    // for (item in 0 until clipData.itemCount){
                    //    val content = item.text.toString()
                    // }
                    // clipboard.addPrimaryClipChangedListener {
                    val text = clipData.getItemAt(0)?.text ?: return@Runnable
                    if (text.length > 200) return@Runnable //prevent issues 85
                    var item = Regex("""\d{7,9}""")
                        .find(text)
                        ?.value ?: Regex(getString(R.string.check_clipboard_policy))
                        .find(text)?.groupValues?.last()?.trim()
                    ?: return@Runnable

                    val pre = PxEZApp.instance.pre
                    if (item == pre.getString("lastclip2", "")) {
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
                            pre.edit { putString("lastclip2", item) }
                        }
                    }
                    // }
                }
            })
        if (AppUpdater.need_check_update) {
            AppUpdater.checkUpgrade(this)
        }
    }

    private fun checkAndRequestPermissions(permissionList: ArrayList<String>) {
        val list = ArrayList(permissionList)
        val it = list.iterator()

        while (it.hasNext()) {
            val permission = it.next()
            val hasPermission = ContextCompat.checkSelfPermission(this, permission)
            if (hasPermission == PackageManager.PERMISSION_GRANTED) {
                it.remove()
            }
        }
        if (list.isEmpty()) {
            return
        }
        val permissions = list.toTypedArray()
        ActivityCompat.requestPermissions(this, permissions, 3000)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        when (requestCode) {
            3000 -> {
                val length = grantResults.size
                var reRequest = false
                for (i in 0 until length) {
                    if (grantResults[i] != PackageManager.PERMISSION_GRANTED) {
                        reRequest = true
                    }
                }
                if (reRequest) {
                    Toasty.error(this, R.string.permission_denied)
                }
            }

            else -> {
            }
        }
    }

    private fun initNavDrawerHeader(header: NavHeaderMainBinding, user: UserEntity) {
        Glide.with(header.imageView.context)
            .load(user.userimage)
            .circleCrop().into(header.imageView)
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

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        return when (item.itemId) {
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
                if (binding.navRail.isVisible) //action_search selection in navRail should be reset
                    binding.navRail.postDelayed(500) { //after onOptionsItemSelected
                        binding.navRail.selectedItemId =
                            binding.navRail.menu[binding.tablayout.selectedTabPosition].itemId
                    }
                SearchActivity.start(this)
                true
            }

            else -> super.onOptionsItemSelected(item)
        }
    }

    private fun clean() {
        MaterialDialogs(this).show {
            setMessage(getString(R.string.cache_clear_message))
            confirmButton { _, _ ->
                CoroutineScope(Dispatchers.IO).launch {
                    Glide.get(applicationContext).clearDiskCache()
                    deleteDir(applicationContext.cacheDir)
                    if (Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
                        deleteDir(applicationContext.externalCacheDir)
                    }
                }
            }
        }
    }

    private fun deleteDir(dir: File?): Boolean {
        if (dir != null && dir.isDirectory) {
            val children = dir.list()
            for (i in children!!.indices) {
                val success = deleteDir(File(dir, children[i]))
                if (!success) {
                    return false
                }
            }
        }
        return dir!!.delete()
    }
}
