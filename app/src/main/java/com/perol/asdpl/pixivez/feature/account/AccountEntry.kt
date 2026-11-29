package com.perol.asdpl.pixivez.feature.account

import android.app.Activity
import android.content.Intent
import android.util.Log
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.loadingindicator.LoadingIndicator
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.base.RinkActivity
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.ui.common.dialog.MaterialDialogs
import kotlinx.coroutines.launch

internal fun Activity.openLogin() {
    if (isFinishing || isDestroyed) return
    startActivity(
        Intent(this, LoginActivity::class.java)
            .setAction("login.try")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
    )
    finish()
}

internal fun Activity.showAccountLoading() {
    setContentView(
        FrameLayout(this).apply {
            addView(
                LoadingIndicator(this@showAccountLoading).apply {
                    contentDescription = getString(R.string.loading)
                },
                FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER),
            )
        },
    )
}

internal fun RinkActivity.observeAccount(onReady: (UserEntity) -> Unit) {
    lifecycleScope.launch {
        repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var errorDialog: AlertDialog? = null
            try {
                AppDataRepo.accountState.collect { state ->
                    if (isFinishing || isDestroyed) return@collect
                    errorDialog?.dismiss()
                    errorDialog = null
                    when (state) {
                        AccountState.Loading -> showAccountLoading()
                        AccountState.LoggedOut -> openLogin()
                        is AccountState.Ready -> onReady(state.user)
                        is AccountState.Failed -> {
                            Log.e(javaClass.simpleName, "Local account load failed", state.error)
                            errorDialog =
                                MaterialDialogs(this@observeAccount).show {
                                    setTitle(R.string.local_account_load_failed)
                                    setPositiveButton(R.string.retry) { _, _ ->
                                        PxEZApp.instance.loadLocalUser()
                                    }
                                    setNegativeButton(android.R.string.cancel) { _, _ -> finish() }
                                    setOnCancelListener { finish() }
                                }
                        }
                    }
                }
            } finally {
                errorDialog?.dismiss()
            }
        }
    }
}
