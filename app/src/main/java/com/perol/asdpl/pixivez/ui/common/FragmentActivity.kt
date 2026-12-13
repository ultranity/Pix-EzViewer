package com.perol.asdpl.pixivez.ui.common

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import androidx.activity.addCallback
import androidx.fragment.app.Fragment
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.databinding.ActivityFragmentHostBinding
import com.perol.asdpl.pixivez.feature.account.AccountFragment
import com.perol.asdpl.pixivez.feature.illust.ZoomFragment
import com.perol.asdpl.pixivez.feature.illust.list.ListSource
import com.perol.asdpl.pixivez.feature.illust.list.PicListFragment
import com.perol.asdpl.pixivez.feature.settings.BlockTagFragment
import com.perol.asdpl.pixivez.feature.settings.CardStyleFragment
import com.perol.asdpl.pixivez.feature.settings.HistoryFragment
import com.perol.asdpl.pixivez.feature.settings.SupportDialog
import com.perol.asdpl.pixivez.feature.settings.ThemeFragment
import com.perol.asdpl.pixivez.feature.user.UsersFragment
import com.perol.asdpl.pixivez.feature.user.list.UserListFragment

class FragmentActivity : RinkActivity() {
    class FragmentItem(
        val factory: () -> Fragment,
        val title: Int?,
    )

    companion object {
        private val fragments =
            mapOf(
                "Account" to FragmentItem(::AccountFragment, R.string.account_management),
                "Block" to FragmentItem(::BlockTagFragment, R.string.block_tag),
                "Theme" to FragmentItem(::ThemeFragment, R.string.theme),
                "CardStyle" to FragmentItem(::CardStyleFragment, R.string.card_style),
                "Users" to FragmentItem(::UsersFragment, null),
                "UserList" to FragmentItem(::UserListFragment, null),
                "History" to FragmentItem(::HistoryFragment, R.string.view_history),
                ZoomFragment.TARGET to FragmentItem(::ZoomFragment, null),
                ListSource.WalkThrough.tag to FragmentItem({ PicListFragment.newInstance(ListSource.WalkThrough) }, R.string.walk_through),
                ListSource.Cache.tag to FragmentItem({ PicListFragment.newInstance(ListSource.Cache) }, R.string.view_cache_repo),
            )

        fun start(
            context: Context,
            target: String,
            titleResID: Int,
            arguments: Bundle? = null,
        ) {
            start(context, target, "$titleResID", arguments)
        }

        fun start(
            context: Context,
            target: String,
            title: String? = null,
            arguments: Bundle? = null,
        ) {
            val intent =
                Intent(context, FragmentActivity::class.java).setAction("$target.start")
            intent.putExtra("target", target)
            intent.putExtra("args", arguments)
            intent.putExtra("title", title)
            context.startActivity(intent)
        }
    }

    // private val target: FragmentItem by argument()

    private lateinit var binding: ActivityFragmentHostBinding
    private val isZoomViewer get() = intent.getStringExtra("target") == ZoomFragment.TARGET

    override fun applyContentInsets(content: View) {
        // The fullscreen viewer insets its controls, leaving the backdrop and image edge to edge.
        if (!isZoomViewer) super.applyContentInsets(content)
    }

    override fun finish() {
        // Release rotation before Android resumes the detail window in the viewer's orientation.
        if (isZoomViewer && requestedOrientation != ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        super.finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFragmentHostBinding.inflate(layoutInflater)
        val targetTag = intent.extras!!.getString("target")!!
        val target = fragments[targetTag]!!
        binding.toolbar.title =
            (intent.extras!!.getString("title")?.toIntOrNull() ?: target.title)
                ?.let { getString(it) } ?: targetTag
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar!!.setDisplayHomeAsUpEnabled(true)
        onBackPressedDispatcher.addCallback {
            if (SupportDialog.checkTime(supportFragmentManager)) {
                finish()
            }
        }

        if (savedInstanceState != null) {
            // TODO: check if need getFragment
            val oldFragment = supportFragmentManager.findFragmentByTag(targetTag)
            if (oldFragment != null) {
                return
            }
        }
        val targetFragment = target.factory()
        intent.extras?.getBundle("args")?.let { args ->
            val fragmentArgs = targetFragment.arguments ?: Bundle()
            fragmentArgs.putAll(args)
            targetFragment.arguments = fragmentArgs
        }
        supportFragmentManager
            .beginTransaction()
            .replace(R.id.nav_host, targetFragment, targetTag)
            .commit()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            android.R.id.home -> finish()
        }
        return super.onOptionsItemSelected(item)
    }

    fun hideAppBar() {
        binding.appBarLayout.visibility = View.GONE
    }
}
