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

package com.perol.asdpl.pixivez.feature.user

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.User
import com.perol.asdpl.pixivez.databinding.ActivityUserMBinding
import com.perol.asdpl.pixivez.feature.account.observeAccount
import com.perol.asdpl.pixivez.feature.account.showAccountLoading
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.withDownloadRoot
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.networks.ServiceFactory
import com.perol.asdpl.pixivez.ui.common.SnackbarAnchor
import com.perol.asdpl.pixivez.ui.common.Toasty
import com.perol.asdpl.pixivez.ui.common.UpToTopListener
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import com.perol.asdpl.pixivez.ui.common.view.AutoTabLayoutMediator
import com.perol.asdpl.pixivez.ui.common.view.loadBGImage
import com.perol.asdpl.pixivez.ui.common.view.loadUserImage
import com.perol.asdpl.pixivez.util.ClipBoardUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlin.math.abs
import com.google.android.material.R as MaterialR

internal fun userHeaderCollapseFraction(
    verticalOffset: Int,
    totalScrollRange: Int,
): Float = if (totalScrollRange <= 0) 0f else (abs(verticalOffset).toFloat() / totalScrollRange).coerceIn(0f, 1f)

class UserMActivity :
    RinkActivity(),
    SnackbarAnchor {
    override fun snackbarAnchor(): View? = if (::binding.isInitialized) binding.fab else null

    companion object {
        fun start(
            context: Context,
            id: Int,
            options: Bundle? = null,
            skipBlock: Boolean = false,
        ) {
            if (!skipBlock && id in BlockViewModel.getBlockUIDs()) {
                Snackbar
                    .make(
                        (context as Activity).findViewById(android.R.id.content),
                        context.getString(R.string.view_user_blocked, id),
                        Snackbar.LENGTH_SHORT,
                    ).setAction(R.string.confirm) {
                        start(context, id, options, true)
                    }.show()
                return
            }
            val intent = Intent(context, UserMActivity::class.java).setAction("user.id.start")
            intent.putExtra(if (UserCacheRepo.get(id) != null) "userid" else "uid", id)
            context.startActivity(intent, options)
        }

        fun start(
            context: Context,
            user: User,
            options: Bundle? = null,
        ) = start(context, user.id, options)

        fun start(
            context: Context,
            options: Bundle? = null,
        ) {
            val intent = Intent(context, UserMActivity::class.java).setAction("user.start")
            context.startActivity(intent, options)
        }

        fun UserEntity.toUser() = User(userid, username, "", ProfileImageUrls(userimage), "", false)

        fun start(
            context: Context,
            user: UserEntity,
            options: Bundle? = null,
        ) {
            val intent = Intent(context, UserMActivity::class.java).setAction("user.entity.start")
            intent.putExtra("user", ServiceFactory.gson.encodeToString(user.toUser()))
            context.startActivity(intent, options)
        }
    }

    var id: Int = 0
    private val pickProfileImage =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            uri ?: return@registerForActivityResult
            Toasty.show(R.string.uploading, context = this)
            viewModel.tryToChangeProfile(uri)
        }

    private val viewModel: UserMViewModel by viewModels()
    private lateinit var binding: ActivityUserMBinding
    private lateinit var user: User
    private var headerCollapseFraction = -1f
    private var expandedToolbarColor = 0
    private var collapsedToolbarColor = 0

    private fun setUser(usr: User) {
        user = usr
        viewModel.showUser(user)
        id = user.id
        binding.textviewUsername.text = user.name
        loadUserImage(binding.imageviewUserimage, user.profile_image_urls.medium)
        viewModel.insertHistory(user)

        if (AppDataRepo.isSelfPage(id)) {
            // binding.imageviewUserimage.transitionName = "CurrentUserImage"
            if (viewModel.currentTab.value == null) viewModel.currentTab.value = 3
            binding.fab.visibility = View.GONE
        } else {
            binding.fab.visibility = View.VISIBLE
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val ready = AppDataRepo.accountState.value as? AccountState.Ready
        super.onCreate(if (ready != null) savedInstanceState else null)
        if (ready != null) initializeContent(ready.user) else showAccountLoading()
        observeAccount { account ->
            if (!::binding.isInitialized) {
                initializeContent(account)
            } else if (binding.root.parent == null) {
                setContentView(binding.root)
            }
        }
    }

    private fun initializeContent(account: UserEntity) {
        binding = ActivityUserMBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar!!.apply {
            setDisplayHomeAsUpEnabled(true)
            setDisplayShowTitleEnabled(false)
        }
        if (intent.extras == null) {
            setUser(account.toUser())
        } else if (intent.extras!!.containsKey("userid")) {
            id = intent.extras!!.getInt("userid")
            UserCacheRepo.get(id)?.let { setUser(it) }
        } else if (intent.extras!!.containsKey("user")) {
            setUser(ServiceFactory.gson.decodeFromString<User>(intent.getStringExtra("user")!!))
        } else if (intent.extras!!.containsKey("uid")) {
            id = intent.getIntExtra("uid", 0)
        }
        // 避免重复加载
        if (viewModel.userDetail.value == null) {
            viewModel.getData(id)
        }
        binding.viewpager.adapter = UserMPagerAdapter(this, id)
        // binding.viewpager.offscreenPageLimit = -1
        val upToTopListener = UpToTopListener(supportFragmentManager)
        AutoTabLayoutMediator(binding.tablayout, binding.viewpager) { tab, position ->
            tab.text = getString(UserMPagerAdapter.getPageTitle(position))
        }.attach().setOnTabReSelectedStrategy { upToTopListener.onTabReselected(it) }
        val inactiveTabColor = MaterialColors.getColor(binding.tablayout, MaterialR.attr.colorOnSurfaceVariant)
        val expandedSelectedTabColor = ThemeUtil.getColorPrimary(this)
        val collapsedSelectedTabColor = MaterialColors.getColor(binding.tablayout, MaterialR.attr.colorOnSurface)
        expandedToolbarColor = MaterialColors.getColor(binding.toolbar, MaterialR.attr.colorOnPrimary)
        collapsedToolbarColor = MaterialColors.getColor(binding.toolbar, MaterialR.attr.colorOnSurface)
        val maxTabShiftPx = 8f * resources.displayMetrics.density
        binding.appBarLayout.addOnOffsetChangedListener { appBar, verticalOffset ->
            val collapseFraction = userHeaderCollapseFraction(verticalOffset, appBar.totalScrollRange)
            if (collapseFraction == headerCollapseFraction) return@addOnOffsetChangedListener
            headerCollapseFraction = collapseFraction
            binding.tablayout.setTabTextColors(
                inactiveTabColor,
                ColorUtils.blendARGB(expandedSelectedTabColor, collapsedSelectedTabColor, collapseFraction),
            )
            val direction = if (binding.tablayout.layoutDirection == View.LAYOUT_DIRECTION_RTL) 1 else -1
            binding.tablayout.translationX = direction * maxTabShiftPx * collapseFraction
            updateToolbarIconColors(collapseFraction)
        }
        viewModel.currentTab.value?.let { binding.viewpager.setCurrentItem(it, false) }
        binding.viewpager.registerOnPageChangeCallback(
            object : ViewPager2.OnPageChangeCallback() {
                override fun onPageSelected(position: Int) {
                    viewModel.currentTab.value = position
                }
            },
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.currentTab.collect { tab ->
                        tab?.let { binding.viewpager.setCurrentItem(it, false) }
                    }
                }
                launch {
                    viewModel.userDetail.collect { detail ->
                        if (detail != null) {
                            if (!::user.isInitialized) setUser(detail.user)
                            loadBGImage(binding.imageviewUserBackground, detail.profile.background_image_url)
                        }
                    }
                }
                launch {
                    combine(viewModel.follow, viewModel.privateFollowed, ::Pair)
                        .collect { (followed, private) ->
                            binding.fab.setIconResource(
                                if (followed) R.drawable.ic_check_white_24dp else R.drawable.ic_add_white_24dp,
                            )
                            binding.fab.setText(
                                when {
                                    !followed -> R.string.follow
                                    private -> R.string.following_private
                                    else -> R.string.following
                                },
                            )
                        }
                }
            }
        }

        binding.fab.setOnClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            viewModel.onFabClick()
        }
        binding.fab.setOnLongClickListener { view ->
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            viewModel.onFabLongClick()
            true
        }

        val shareLink = "https://www.pixiv.net/member.php?id=$id"
        binding.imageviewUserimage.setOnClickListener {
            val allOptions = resources.getStringArray(R.array.user_profile)
            val author = resolvedAuthor()
            val actions =
                buildList {
                    add(0 to allOptions[0])
                    if (author != null) add(1 to allOptions[1])
                    if (AppDataRepo.isSelfPage(id) && allOptions.size > 2) add(2 to allOptions[2])
                }
            MaterialAlertDialogBuilder(this)
                .setItems(actions.map { it.second }.toTypedArray()) { _, which ->
                    when (actions[which].first) {
                        0 -> {
                            ClipBoardUtil.putTextIntoClipboard(this, shareLink, label = "share Link")
                        }

                        1 -> {
                            val current = resolvedAuthor() ?: return@setItems
                            withDownloadRoot {
                                Works.saveProfileImage(
                                    current.profile_image_urls.medium,
                                    "user_${current.id}.png",
                                )
                            }
                        }

                        else -> {
                            pickProfileImage.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        }
                    }
                }.show()
        }
    }

    internal fun resolvedAuthor(): User? = viewModel.userDetail.value?.user ?: if (::user.isInitialized) user else null

    override fun applyContentInsets(content: View) {
        applySafeContentInsets(content, content.findViewById<ViewGroup>(R.id.viewpager))
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.menu_userx, menu)
        updateToolbarIconColors(headerCollapseFraction)
        // hide block user option if current user is self
        if (AppDataRepo.isSelfPage(id)) {
            menu.findItem(R.id.action_block_user).isVisible = false
        }
        return true
    }

    private fun updateToolbarIconColors(collapseFraction: Float) {
        val fraction = collapseFraction.coerceIn(0f, 1f)
        val color = ColorUtils.blendARGB(expandedToolbarColor, collapsedToolbarColor, fraction)
        binding.toolbar.setNavigationIconTint(color)
        binding.toolbar.overflowIcon
            ?.mutate()
            ?.setTint(color)
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finishAfterTransition()
            R.id.action_block_user -> block()
            R.id.action_share -> share()
        }
        return super.onOptionsItemSelected(item)
    }

    private fun block() {
        MaterialDialogs(this).show {
            setTitle(R.string.block_user)
            confirmButton { _, _ ->
                binding.viewpager.adapter = null
                lifecycleScope.launch {
                    withContext(Dispatchers.IO) {
                        BlockViewModel.insertBlockUser(id)
                    }
                    if (!isFinishing && !isDestroyed) finishAfterTransition()
                }
            }
            cancelButton()
        }
    }

    private fun share() {
        val textIntent = Intent(Intent.ACTION_SEND)
        textIntent.type = "text/plain"
        textIntent.putExtra(Intent.EXTRA_TEXT, "https://www.pixiv.net/member.php?id=$id")
        startActivity(Intent.createChooser(textIntent, getString(R.string.share)))
    }
}
