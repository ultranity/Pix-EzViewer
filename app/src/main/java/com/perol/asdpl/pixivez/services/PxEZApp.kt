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

package com.perol.asdpl.pixivez.services

import android.app.Activity
import android.app.Application
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatDelegate
import androidx.preference.PreferenceManager
import com.ketch.DownloadConfig
import com.ketch.Ketch
import com.ketch.Status
import com.perol.asdpl.pixivez.BuildConfig
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.networks.RefreshToken
import com.perol.asdpl.pixivez.networks.RestClient
import com.perol.asdpl.pixivez.networks.NetworkRecovery
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import com.perol.asdpl.pixivez.networks.bypass.BypassRuleStore
import com.perol.asdpl.pixivez.objects.CrashHandler
import com.perol.asdpl.pixivez.objects.FastKVLogger
import com.perol.asdpl.pixivez.objects.LanguageUtil
import com.perol.asdpl.pixivez.objects.Storage
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.ui.account.LoginActivity
import com.perol.asdpl.pixivez.ui.account.NewUserActivity
import com.perol.asdpl.pixivez.ui.account.openLogin
import io.fastkv.FastKVConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

class PxEZApp : Application() {
    lateinit var pre: SharedPreferences
    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("PxEZApp", "Exception in DownloadManager Scope: ${throwable.message}")
    }

    val applicationScope = CoroutineScope(Dispatchers.IO + SupervisorJob() + exceptionHandler)
    private var resumedActivity: Activity? = null
    private var pendingLogin = false
    lateinit var ketch: Ketch
    private val downloadInitialization = CompletableDeferred<Unit>()
    private val successMutex = Mutex()
    override fun onCreate() {
        super.onCreate()
        instance = this
        // LeakCanary.install(this);
        pre = PreferenceManager.getDefaultSharedPreferences(this)
        NetworkRecovery.register(this, applicationScope)
        FastKVConfig.setLogger(FastKVLogger())
        FastKVConfig.setExecutor(Dispatchers.IO.asExecutor())
        AppCompatDelegate.setDefaultNightMode(pre.getString("dark_mode", "-1")!!.toInt())
        reloadPreferenceMirrors()
        loadLocalUser()
        if (pre.getBoolean("crashreport", true)) {
            CrashHandler.instance.init()
        }

        //val workManager = WorkManager.getInstance(this) //todo: config download concurrency
        ketch = Ketch.builder().setOkHttpClient(RestClient.downloadHttpClient)
            .enableLogs(BuildConfig.DEBUG)
            .setDownloadConfig(DownloadConfig(renameWhenConflict = false)).build(this)
        DownloadProgressNotification(this).observe(ketch, applicationScope)

        applicationScope.launch {
            try {
                initializeDownloads()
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
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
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

            //override fun onActivityPostDestroyed(activity: Activity) {
            //    super.onActivityPostDestroyed(activity)
            //}

            override fun onActivityDestroyed(activity: Activity) {
                ActivityCollector.discard(activity)
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {
                //
            }
        })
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
                    Log.e("PxEZApp", "Could not mark the account for login", error)
                }
            }
        }
    }

    internal fun reloadPreferenceMirrors() {
        animationEnable = pre.getBoolean("animation", false)
        ShowDownloadToast = pre.getBoolean("ShowDownloadToast", true)
        CollectMode = pre.getString("CollectMode", "0")?.toInt() ?: 0
        R18Private = pre.getBoolean("R18Private", true)
        RestrictFolder = pre.getBoolean("R18Folder", false)
        RestrictFolderPath = pre.getString("R18FolderPath", "xRestrict/")!!
        restrictSanity = pre.getInt("restrictSanity", 8)
        TagSeparator = pre.getString("TagSeparator", "#")!!
        saveformat = pre.getString("filesaveformat", "{illustid}({userid})_{title}_{part}{type}")!!
        locale = LanguageUtil.langToLocale(pre.getString("language", "-1")!!.toInt())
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
            Log.e("PxEZApp", "Cannot initialize the download folder", e)
        }
        val resumePaused = pre.getBoolean("resume_unfinished_task", true)
        for (download in ketch.getAllDownloads()) {
            try {
                when {
                    download.status == Status.CANCELLED -> ketch.clearDbX(download.id, false)
                    download.status == Status.SUCCESS -> {
                        if (!isStaged(download)) ketch.clearDbX(download.id, false)
                    }
                    !isStaged(download) -> migrateLegacyDownload(download, resumePaused)
                    resumePaused && download.status in setOf(Status.FAILED, Status.PAUSED) ->
                        ketch.resumeX(download.id)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PxEZApp", "Cannot restore download ${download.id}", e)
            }
        }
        cleanupStaging(ketch.getAllDownloads())
        if (Storage.root.value != null) commitFinishedDownloads(clearCommittedRecords = true)
    }

    suspend fun enqueueRecorded(download: com.ketch.DownloadModel): Int {
        return enqueueRecorded(
            download.url,
            download.fileName,
            download.tag,
            download.metaData,
            download.headers,
            download.path
        )
    }

    suspend fun enqueueRecorded(
        url: String,
        fileName: String,
        tag: String,
        metadataJson: String,
        headers: HashMap<String, String> = hashMapOf(),
        sourcePath: String? = null
    ): Int {
        require(fileName.isNotBlank() && !fileName.startsWith('/') && !fileName.startsWith('\\')) {
            "Invalid download filename"
        }
        val metadata = gson.decodeFromString<IllustD>(metadataJson)
        val relativeDirectory = if (
            metadata.restricted && RestrictFolder
        ) RestrictFolderPath else ""
        val segments = downloadStagingSegments(
            Storage.stagingRoot,
            sourcePath,
            fileName,
            relativeDirectory
        )
        val staging = segments.fold(Storage.stagingRoot, ::File)
        return ketch.downloadSync(
            url = url,
            path = staging.parentFile!!.absolutePath,
            fileName = staging.name,
            tag = tag,
            metaData = metadataJson,
            headers = headers
        )
    }

    suspend fun resumeDownload(download: com.ketch.DownloadModel) {
        awaitDownloadInitialization()
        if (download.status == Status.SUCCESS) {
            commitFinishedDownloads()
        } else if (isStaged(download)) {
            ketch.resumeX(download.id)
        } else {
            migrateLegacyDownload(download, resumePaused = true)
        }
    }

    suspend fun retryDownload(download: com.ketch.DownloadModel) {
        awaitDownloadInitialization()
        when {
            download.status == Status.SUCCESS -> commitFinishedDownloads()
            isStaged(download) -> ketch.retryX(download.id)
            else -> migrateLegacyDownload(download, resumePaused = true)
        }
    }

    suspend fun resumeAllDownloads() {
        awaitDownloadInitialization()
        for (download in ketch.getAllDownloads()) {
            if (download.status == Status.FAILED || download.status == Status.PAUSED ||
                download.status == Status.QUEUED
            ) {
                resumeDownload(download)
            }
        }
    }

    suspend fun clearDownload(download: com.ketch.DownloadModel) {
        awaitDownloadInitialization()
        ketch.clearDbX(download.id, isStaged(download))
    }

    suspend fun clearAllDownloads() {
        awaitDownloadInitialization()
        for (download in ketch.getAllDownloads()) clearDownload(download)
    }

    suspend fun clearCommittedDownloads() {
        awaitDownloadInitialization()
        ketch.getDownloadModelByStatus(Status.SUCCESS)
            .filter { isStaged(it) && !File(it.path, it.fileName).isFile }
            .forEach { ketch.clearDbX(it.id, false) }
    }

    private suspend fun migrateLegacyDownload(
        download: com.ketch.DownloadModel,
        resumePaused: Boolean
    ) {
        if (download.status == Status.QUEUED ||
            download.status == Status.STARTED ||
            download.status == Status.PROGRESS
        ) {
            ketch.pauseX(download.id)
        }
        val newId = enqueueRecorded(download)
        ketch.clearDbX(download.id, false)
        if (!resumePaused &&
            (download.status == Status.FAILED || download.status == Status.PAUSED)
        ) {
            ketch.pauseX(newId)
        }
    }

    private suspend fun commitFinishedDownloads(clearCommittedRecords: Boolean = false) {
        var rootNeedsValidation = false
        var lastFailure: Exception? = null
        successMutex.withLock {
            if (Storage.root.value == null) return
        for (download in ketch.getDownloadModelByStatus(Status.SUCCESS).filter(::isStaged)) {
                try {
                    val committed = Works.commitDownload(download)
                    if (committed != null && ShowDownloadToast) {
                        val illust = gson.decodeFromString<IllustD>(download.metaData)
                        withContext(Dispatchers.Main) {
                            Toasty.success(
                                this@PxEZApp,
                                "${illust.title} ${illust.pString()}${getString(R.string.savesuccess)}"
                            )
                        }
                    }
                    if (clearCommittedRecords) ketch.clearDbX(download.id, false)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    rootNeedsValidation = true
                    lastFailure = e
                    Log.e("PxEZApp", "commit ${download.id}", e)
                }
            }
        }
        if (rootNeedsValidation) {
            val validRoot = withContext(Dispatchers.IO) { Storage.revalidate() }
            if (validRoot != null) {
                CrashHandler.instance.e(
                    "PxEZApp",
                    "Could not save a completed download",
                    lastFailure,
                    toast = true
                )
            }
        }
    }

    private fun cleanupStaging(downloads: List<com.ketch.DownloadModel>) {
        val retained = downloads
            .filter {
                isStaged(it) &&
                    it.status != Status.CANCELLED
            }
            .flatMap {
                val relative = File(it.path, it.fileName).canonicalFile
                    .relativeTo(Storage.stagingRoot.canonicalFile)
                    .invariantSeparatorsPath
                listOf(relative, "$relative.temp")
            }
            .toSet()
        fun removeOrphans(directory: File) {
            directory.listFiles()?.forEach { file ->
                val filePath = file.canonicalPath
                if (!filePath.startsWith(Storage.stagingRoot.canonicalPath + File.separator)) {
                    return@forEach
                }
                if (file.isDirectory) {
                    removeOrphans(file)
                    if (file.listFiles()?.isEmpty() == true) file.delete()
                } else if (
                    file.canonicalFile.relativeTo(Storage.stagingRoot.canonicalFile)
                        .invariantSeparatorsPath !in retained
                ) {
                    file.delete()
                }
            }
        }
        removeOrphans(Storage.stagingRoot)
    }

    private fun isStaged(download: com.ketch.DownloadModel): Boolean {
        return isInDownloadStaging(Storage.stagingRoot, download.path, download.fileName)
    }

    private fun showLoginIfRequired(activity: Activity) {
        if (!pendingLogin || activity.isFinishing) return
        if (AppDataRepo.accountState.value != AccountState.LoggedOut) {
            pendingLogin = false
            return
        }
        if (activity is NewUserActivity ||
            (activity.intent?.data?.scheme == "pixiv" && activity.intent?.data?.host == "account")
        ) return
        pendingLogin = false
        Toasty.warning(activity, R.string.login_expired)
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
        @JvmStatic
        var RestrictFolder: Boolean = false

        @JvmStatic
        var RestrictFolderPath = "xrestrict"

        @JvmStatic
        var restrictSanity: Int = 8

        @JvmStatic
        var saveformat = ""

        @JvmStatic
        var locale: Locale = Locale.SIMPLIFIED_CHINESE

        @JvmStatic
        var animationEnable: Boolean = false

        @JvmStatic
        var R18Private: Boolean = true

        @JvmStatic
        var ShowDownloadToast: Boolean = true

        @JvmStatic
        var CollectMode: Int = 0

        @JvmStatic
        var TagSeparator: String = "#"

        lateinit var instance: PxEZApp
    }
}
