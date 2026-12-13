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

package com.perol.asdpl.pixivez.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.preference.PreferenceManager
import androidx.work.Configuration
import com.ketch.DownloadConfig
import com.ketch.Ketch
import com.ketch.Status
import com.perol.asdpl.pixivez.BuildConfig
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.AppLogs
import com.perol.asdpl.pixivez.app.CrashHandler
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.migrateLegacySettings
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.account.LoginActivity
import com.perol.asdpl.pixivez.feature.account.NewUserActivity
import com.perol.asdpl.pixivez.feature.account.openLogin
import com.perol.asdpl.pixivez.feature.download.DownloadHistory
import com.perol.asdpl.pixivez.feature.download.DownloadProgressNotification
import com.perol.asdpl.pixivez.feature.download.DownloadQueues
import com.perol.asdpl.pixivez.feature.download.DownloadSlots
import com.perol.asdpl.pixivez.feature.download.IllustD
import com.perol.asdpl.pixivez.feature.download.KetchQueue
import com.perol.asdpl.pixivez.feature.download.UgoiraDownloads
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.isStaged
import com.perol.asdpl.pixivez.feature.settings.BlockViewModel
import com.perol.asdpl.pixivez.networks.NetworkRecovery
import com.perol.asdpl.pixivez.networks.RefreshToken
import com.perol.asdpl.pixivez.networks.RestClient
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.networks.bypass.BypassRuleStore
import com.perol.asdpl.pixivez.ui.common.FeedbackKind
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

class PxEZApp :
    Application(),
    Configuration.Provider {
    internal lateinit var settings: AppSettings
        private set
    private val exceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            Timber.e(throwable, "Exception in download manager scope")
        }

    val applicationScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
    internal var resumedActivity: Activity? = null
        private set
    private var pendingLogin = false
    lateinit var ketch: Ketch
        private set
    internal lateinit var downloadSlots: DownloadSlots
        private set
    private val downloadInitialization = CompletableDeferred<Unit>()
    private val successMutex = Mutex()

    // Ketch's download worker reads the network with blocking calls on the worker's coroutine context. WorkManager's
    // default context is Dispatchers.Default, which has one thread per CPU core and would cap simultaneous downloads
    // below the setting on smaller devices, so workers run on Dispatchers.IO.
    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerCoroutineContext(Dispatchers.IO).build()

    override fun onCreate() {
        super.onCreate()
        instance = this
        settings = AppSettings(PreferenceManager.getDefaultSharedPreferences(this))
        settings.migrateLegacySettings()
        AppLogs.plant(filesDir)
        if (settings.crashReport) CrashHandler.install(filesDir)
        NetworkRecovery.register(this, applicationScope)
        AppCompatDelegate.setDefaultNightMode(settings.nightMode)
        loadLocalUser()
        applicationScope.launch {
            BlockViewModel.loadBlockTags()
            BlockViewModel.loadBlockUsers()
        }

        downloadSlots = DownloadSlots(settings.simultaneousDownloads)
        applicationScope.launch { settings.simultaneousDownloadsChanges.collect(downloadSlots::setLimit) }
        ketch =
            Ketch
                .builder()
                .setOkHttpClient(RestClient.downloadHttpClient)
                .enableLogs(BuildConfig.DEBUG)
                .setDownloadConfig(DownloadConfig(renameWhenConflict = false))
                .build(this)
        DownloadProgressNotification(this).observe(DownloadQueues.tasks, applicationScope)
        DownloadHistory.start(applicationScope)

        applicationScope.launch {
            try {
                initializeDownloads()
                WorkDownloadStates.observe(DownloadQueues.tasks, applicationScope)
                downloadInitialization.complete(Unit)
            } catch (e: Exception) {
                downloadInitialization.completeExceptionally(e)
                throw e
            }
            launch {
                Storage.root.collect { root ->
                    if (root != null) commitFinishedDownloads()
                }
            }
            launch {
                ketch.observeDownloadsByStatus(Status.SUCCESS).collect {
                    if (Storage.root.value != null) commitFinishedDownloads()
                }
            }
        }
        BypassRuleStore.init(this)
        registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacks {
                override fun onActivityCreated(
                    activity: Activity,
                    savedInstanceState: Bundle?,
                ) {
                    ActivityCollector.collect(activity)
                }

                override fun onActivityStarted(activity: Activity) {
                }

                override fun onActivityResumed(activity: Activity) {
                    resumedActivity = activity
                    showLoginIfRequired(activity)
                }

                override fun onActivityPaused(activity: Activity) {
                    if (resumedActivity === activity) resumedActivity = null
                }

                override fun onActivityStopped(activity: Activity) {
                }

                // override fun onActivityPostDestroyed(activity: Activity) {
                //    super.onActivityPostDestroyed(activity)
                // }

                override fun onActivityDestroyed(activity: Activity) {
                    ActivityCollector.discard(activity)
                }

                override fun onActivitySaveInstanceState(
                    activity: Activity,
                    outState: Bundle,
                ) {
                    //
                }
            },
        )
        applicationScope.launch(Dispatchers.Main.immediate) {
            RefreshToken.getInstance().events.collect { event ->
                try {
                    if (AppDataRepo.markLoginRequired(event.accountId, event.refreshToken)) {
                        pendingLogin = true
                        resumedActivity?.let(::showLoginIfRequired)
                    }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Timber.e(error, "Could not mark the account for login")
                }
            }
        }
    }

    internal fun loadLocalUser() {
        applicationScope.launch { AppDataRepo.loadLocalUser() }
    }

    suspend fun awaitDownloadInitialization() = downloadInitialization.await()

    private suspend fun initializeDownloads() {
        try {
            Storage.init()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "Cannot initialize the download folder")
        }
        val resumePaused = settings.resumeUnfinishedTask
        KetchQueue.restore(resumePaused)
        if (Storage.root.value != null) commitFinishedDownloads(clearCommittedRecords = true)
        UgoiraDownloads.restore(resumePaused)
    }

    internal suspend fun commitFinishedDownloads(
        clearCommittedRecords: Boolean = false,
        onlyId: Int? = null,
    ) {
        var rootNeedsValidation = false
        var lastFailure: Exception? = null
        successMutex.withLock {
            if (Storage.root.value == null) return
            val rows =
                if (onlyId == null) {
                    ketch.getDownloadModelByStatus(Status.SUCCESS)
                } else {
                    listOfNotNull(ketch.getDownloadModelById(onlyId)?.takeIf { it.status == Status.SUCCESS })
                }
            for (download in rows.filter { it.isStaged() }) {
                try {
                    val committed = Works.commitDownload(download)
                    if (committed != null) {
                        WorkDownloadStates.onPageSaved(download.id)
                        FeedbackKind.DownloadSaved.show {
                            val illust = gson.decodeFromString<IllustD>(download.metaData)
                            val saved = ContextCompat.getString(this, R.string.savesuccess)
                            Toasty.show("${illust.title} ${illust.pString()}$saved")
                        }
                    }
                    // A blocked save still owns its staged file. A queued re-download also needs its row.
                    if (clearCommittedRecords && !KetchQueue.handles(download.id) && !File(download.path, download.fileName).isFile) {
                        ketch.clearDbX(download.id, false)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    WorkDownloadStates.onPageSaveFailed(download.id)
                    rootNeedsValidation = true
                    lastFailure = e
                    Timber.e(e, "Could not commit download %s", download.id)
                }
            }
        }
        if (rootNeedsValidation) {
            val validRoot = withContext(Dispatchers.IO) { Storage.revalidate() }
            if (validRoot != null) {
                val message = "Could not save a completed download"
                Toasty.show(message + (lastFailure?.message?.let { ": $it" } ?: ""), Toast.LENGTH_LONG)
            }
        }
    }

    private fun showLoginIfRequired(activity: Activity) {
        if (!pendingLogin || activity.isFinishing) return
        if (AppDataRepo.accountState.value != AccountState.LoggedOut) {
            pendingLogin = false
            return
        }
        if (activity is NewUserActivity ||
            (activity.intent?.data?.scheme == "pixiv" && activity.intent?.data?.host == "account")
        ) {
            return
        }
        pendingLogin = false
        Toasty.show(R.string.login_expired, Toast.LENGTH_LONG, context = activity)
        if (activity !is LoginActivity) activity.openLogin()
    }

    object ActivityCollector {
        @JvmStatic
        private val activityList = mutableListOf<Activity>()

        @JvmStatic
        fun collect(activity: Activity) {
            activityList.add(activity)
        }

        @JvmStatic
        fun discard(activity: Activity) {
            activityList.remove(activity)
        }

        @JvmStatic
        fun recreate() {
            for (i in activityList.size - 1 downTo 0) {
                activityList[i].recreate()
            }
        }
    }

    companion object {
        lateinit var instance: PxEZApp
    }
}
