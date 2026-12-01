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

package com.perol.asdpl.pixivez.base

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.appSettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.download.DownloadRootRequests
import com.perol.asdpl.pixivez.feature.download.shouldRequestDownloadNotifications
import com.perol.asdpl.pixivez.feature.settings.ThemeUtil
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import com.google.android.material.R as MaterialR

// base activity with i18n +Theme support
abstract class RinkActivity : AppCompatActivity() {
    private val downloadRequests: DownloadRootRequests by viewModels()
    private var checkingDownloadRoot: Job? = null
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            downloadRequests.requestingNotifications = false
            if (downloadRequests.actions.isNotEmpty()) resolveDownloadRoot()
        }

    private val pickDownloadRoot =
        registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            downloadRequests.picking = false
            Timber.tag("Storage").i("download folder picked: %s", uri)
            if (uri == null) downloadRequests.actions.clear() else resolveDownloadRoot(uri)
        }

    internal fun requestDownloadRoot(action: suspend () -> Unit) {
        downloadRequests.actions.addLast(action)
        checkPendingDownloadRoot()
    }

    override fun onStart() {
        super.onStart()
        checkPendingDownloadRoot()
    }

    private fun checkPendingDownloadRoot() {
        if (downloadRequests.actions.isNotEmpty() &&
            !downloadRequests.picking &&
            !downloadRequests.requestingNotifications &&
            checkingDownloadRoot?.isActive != true
        ) {
            resolveDownloadRoot()
        }
    }

    private fun resolveDownloadRoot(selected: Uri? = null) {
        checkingDownloadRoot =
            lifecycleScope.launch {
                try {
                    val root =
                        withContext(Dispatchers.IO) {
                            if (selected == null) {
                                Storage.revalidate()
                            } else {
                                Storage.setRoot(selected)
                                Storage.root.value
                            }
                        }
                    if (root == null) {
                        val start = withContext(Dispatchers.IO) { Storage.pickerStart() }
                        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
                        downloadRequests.picking = true
                        pickDownloadRoot.launch(start)
                        return@launch
                    }
                    if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
                    if (downloadRequests.actions.isNotEmpty() && requestDownloadNotifications()) return@launch
                    while (downloadRequests.actions.isNotEmpty()) {
                        val action = downloadRequests.actions.removeFirst()
                        PxEZApp.instance.applicationScope.launch {
                            try {
                                PxEZApp.instance.awaitDownloadInitialization()
                                action()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                val message = "save failed"
                                Timber.tag("Download").e(e, message)
                                Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    downloadRequests.picking = false
                    downloadRequests.actions.clear()
                    val message = "storage folder unavailable"
                    Timber.tag("Download").e(e, message)
                    Toasty.show(message + (e.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
                }
            }
    }

    protected var className = javaClass.simpleName + " "
    // private val Activity.simpleName get() = javaClass.simpleName

    private fun requestDownloadNotifications(): Boolean {
        if (!appSettings.showDownloadProgressNotification) return false
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val granted = ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
        val previouslyRequested = appSettings.downloadNotificationRequested
        if (!shouldRequestDownloadNotifications(Build.VERSION.SDK_INT, granted, previouslyRequested)) return false

        requestNotificationPermission.launch(permission)
        downloadRequests.requestingNotifications = true
        appSettings.downloadNotificationRequested = true
        return true
    }

    override fun setContentView(view: View) {
        super.setContentView(view)
        applyContentInsets(view)
    }

    protected open fun applyContentInsets(content: View) {
        applySafeContentInsets(content)
    }

    protected fun applySafeContentInsets(
        content: View,
        scrollingContent: ViewGroup? = null,
        bottomControls: List<View> = emptyList(),
    ) {
        val left = content.paddingLeft
        val top = content.paddingTop
        val right = content.paddingRight
        val bottom = content.paddingBottom
        val scrollingBottom = scrollingContent?.paddingBottom ?: 0
        val controlMargins =
            bottomControls.associateWith {
                (it.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin
            }
        scrollingContent?.clipToPadding = false
        val appBar = content.findAppBar()?.also { paintStatusBar(it) }
        ViewCompat.setOnApplyWindowInsetsListener(content) { _, insets ->
            val safe =
                insets.getInsets(
                    WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout(),
                )
            val bottomInset = maxOf(safe.bottom, insets.getInsets(WindowInsetsCompat.Type.ime()).bottom)
            content.updatePadding(
                left = left + safe.left,
                top = top + if (appBar == null) safe.top else 0,
                right = right + safe.right,
                bottom = bottom + if (scrollingContent == null) bottomInset else 0,
            )
            scrollingContent?.updatePadding(bottom = scrollingBottom + bottomInset)
            controlMargins.forEach { (control, margin) ->
                val safeMargin = margin + bottomInset
                if ((control.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin != safeMargin) {
                    control.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = safeMargin }
                }
            }
            // The app bar takes the status bar inset itself; everything else is handled here.
            if (appBar == null) WindowInsetsCompat.CONSUMED else insets.inset(safe.left, 0, safe.right, bottomInset)
        }
        ViewCompat.requestApplyInsets(content)
    }

    /**
     * Extends the app bar under the transparent status bar and fills that strip with its color.
     */
    protected fun paintStatusBar(
        appBar: AppBarLayout,
        explicit: Int? = null,
    ) {
        appBar.fitsSystemWindows = true
        val toolbar = appBar.getChildAt(0) as? MaterialToolbar
        val toolbarColor =
            when (val background = toolbar?.background) {
                is ColorDrawable -> background.color
                is MaterialShapeDrawable -> background.fillColor?.defaultColor
                else -> null
            }
        val color =
            explicit
                ?: toolbarColor?.takeIf { Color.alpha(it) == 255 }
                ?: appBar.materialShapeBackground?.fillColor?.defaultColor
                ?: MaterialColors.getColor(appBar, MaterialR.attr.colorSurface)
        appBar.setStatusBarForegroundColor(color)
        paintStatusBar(color)
    }

    /** Sets status bar icon contrast for a surface already drawn behind the bar. */
    protected fun paintStatusBar(color: Int) {
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = MaterialColors.isColorLight(color)
    }

    private fun View.findAppBar(): AppBarLayout? =
        when (this) {
            is AppBarLayout -> this
            is ViewGroup -> (0 until childCount).firstNotNullOfOrNull { getChildAt(it).findAppBar() }
            else -> null
        }

    protected open val sharedElementTargetId: Int = android.R.id.content

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeUtil.themeInit(this)
        enableEdgeToEdge()
        configureWindowMotion(sharedElementTargetId)
    }
}
