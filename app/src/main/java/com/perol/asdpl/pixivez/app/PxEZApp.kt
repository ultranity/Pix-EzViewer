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
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.feature.account.LoginActivity
import com.perol.asdpl.pixivez.feature.account.NewUserActivity
import com.perol.asdpl.pixivez.feature.account.openLogin
import com.perol.asdpl.pixivez.feature.download.DownloadHistory
import com.perol.asdpl.pixivez.feature.download.DownloadProgressNotification
import com.perol.asdpl.pixivez.feature.download.IllustD
import com.perol.asdpl.pixivez.feature.download.UgoiraDownloads
import com.perol.asdpl.pixivez.feature.download.WorkDownloadStates
import com.perol.asdpl.pixivez.feature.download.Works
import com.perol.asdpl.pixivez.feature.download.downloadStagingSegments
import com.perol.asdpl.pixivez.feature.download.isInDownloadStaging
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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

class PxEZApp : Application() {
    internal lateinit var settings: AppSettings
        private set
    private val exceptionHandler =
        CoroutineExceptionHandler { _, throwable ->
            Timber.e(throwable, "Exception in download manager scope")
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
        settings = AppSettings(PreferenceManager.getDefaultSharedPreferences(this))
        AppLogs.plant(filesDir)
        if (settings.crashReport) CrashHandler.install(filesDir)
        NetworkRecovery.register(this, applicationScope)
        AppCompatDelegate.setDefaultNightMode(settings.nightMode)
        loadLocalUser()

        ketch =
            Ketch
                .builder()
                .setOkHttpClient(RestClient.downloadHttpClient)
                .enableLogs(BuildConfig.DEBUG)
                .setDownloadConfig(DownloadConfig(renameWhenConflict = false))
                .build(this)
        DownloadProgressNotification(this).observe(allDownloads(), applicationScope)
        DownloadHistory.start(applicationScope)

        applicationScope.launch {
            try {
                initializeDownloads()
                WorkDownloadStates.observe(allDownloads(), applicationScope)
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
                Timber.e(e, "Cannot restore download %s", download.id)
            }
        }
        cleanupStaging(ketch.getAllDownloads())
        if (Storage.root.value != null) commitFinishedDownloads(clearCommittedRecords = true)
        UgoiraDownloads.restore(resumePaused)
    }

    /** The download queue: Ketch's tasks and the ugoira saves, in the order they were queued. */
    fun allDownloads(): Flow<List<com.ketch.DownloadModel>> =
        combine(ketch.observeDownloads(), UgoiraDownloads.downloads) { tasks, ugoira ->
            if (ugoira.isEmpty()) tasks else (tasks + ugoira).sortedBy { it.timeQueued }
        }

    suspend fun downloadsByTag(tag: String): List<com.ketch.DownloadModel> =
        ketch.getDownloadModelByTag(tag) + UgoiraDownloads.all().filter { it.tag == tag }

    suspend fun downloadById(id: Int): com.ketch.DownloadModel? =
        UgoiraDownloads.all().firstOrNull { it.id == id } ?: ketch.getDownloadModelById(id)

    suspend fun pauseDownload(download: com.ketch.DownloadModel) {
        if (UgoiraDownloads.owns(download.id)) UgoiraDownloads.pause(download.id) else ketch.pauseX(download.id)
    }

    /** Downloads a finished task again: commits a staged file, or fetches it once more. */
    suspend fun downloadAgain(download: com.ketch.DownloadModel) {
        when {
            UgoiraDownloads.owns(download.id) -> UgoiraDownloads.resume(download.id)
            isStaged(download) && File(download.path, download.fileName).isFile -> resumeDownload(download)
            else -> enqueueRecorded(download)
        }
    }

    suspend fun enqueueRecorded(download: com.ketch.DownloadModel): Int =
        enqueueRecorded(
            download.url,
            download.fileName,
            download.tag,
            download.metaData,
            download.headers,
            download.path,
        )

    suspend fun enqueueRecorded(
        url: String,
        fileName: String,
        tag: String,
        metadataJson: String,
        headers: HashMap<String, String> = hashMapOf(),
        sourcePath: String? = null,
    ): Int {
        require(fileName.isNotBlank() && !fileName.startsWith('/') && !fileName.startsWith('\\')) {
            "Invalid download filename"
        }
        val metadata = gson.decodeFromString<IllustD>(metadataJson)
        val relativeDirectory =
            if (
                metadata.restricted && settings.restrictFolder
            ) {
                settings.restrictFolderPath
            } else {
                ""
            }
        val segments =
            downloadStagingSegments(
                Storage.stagingRoot,
                sourcePath,
                fileName,
                relativeDirectory,
            )
        val staging = segments.fold(Storage.stagingRoot, ::File)
        return ketch.downloadSync(
            url = url,
            path = staging.parentFile!!.absolutePath,
            fileName = staging.name,
            tag = tag,
            metaData = metadataJson,
            headers = headers,
        )
    }

    suspend fun resumeDownload(download: com.ketch.DownloadModel) {
        awaitDownloadInitialization()
        if (UgoiraDownloads.owns(download.id)) {
            UgoiraDownloads.resume(download.id)
        } else if (download.status == Status.SUCCESS) {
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
            UgoiraDownloads.owns(download.id) -> UgoiraDownloads.resume(download.id)
            download.status == Status.SUCCESS -> commitFinishedDownloads()
            isStaged(download) -> ketch.retryX(download.id)
            else -> migrateLegacyDownload(download, resumePaused = true)
        }
    }

    suspend fun clearDownload(download: com.ketch.DownloadModel) {
        awaitDownloadInitialization()
        if (UgoiraDownloads.owns(download.id)) {
            UgoiraDownloads.remove(download.id)
        } else {
            ketch.clearDbX(download.id, isStaged(download))
        }
    }

    suspend fun clearAllDownloads() {
        awaitDownloadInitialization()
        for (download in ketch.getAllDownloads() + UgoiraDownloads.all()) clearDownload(download)
    }

    internal suspend fun committedDownloadRecords(): List<com.ketch.DownloadModel> {
        awaitDownloadInitialization()
        return ketch
            .getDownloadModelByStatus(Status.SUCCESS)
            .filter { isStaged(it) && !File(it.path, it.fileName).isFile } +
            UgoiraDownloads.all().filter { it.status == Status.SUCCESS }
    }

    private suspend fun migrateLegacyDownload(
        download: com.ketch.DownloadModel,
        resumePaused: Boolean,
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
                    if (committed != null) {
                        WorkDownloadStates.onPageSaved(download.id)
                        FeedbackKind.DownloadSaved.show {
                            val illust = gson.decodeFromString<IllustD>(download.metaData)
                            val saved = ContextCompat.getString(this, R.string.savesuccess)
                            Toasty.show("${illust.title} ${illust.pString()}$saved")
                        }
                    }
                    if (clearCommittedRecords) ketch.clearDbX(download.id, false)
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

    private fun cleanupStaging(downloads: List<com.ketch.DownloadModel>) {
        val retained =
            downloads
                .filter {
                    isStaged(it) &&
                        it.status != Status.CANCELLED
                }.flatMap {
                    val relative =
                        File(it.path, it.fileName)
                            .canonicalFile
                            .relativeTo(Storage.stagingRoot.canonicalFile)
                            .invariantSeparatorsPath
                    listOf(relative, "$relative.temp")
                }.toSet()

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
                    file.canonicalFile
                        .relativeTo(Storage.stagingRoot.canonicalFile)
                        .invariantSeparatorsPath !in retained
                ) {
                    file.delete()
                }
            }
        }
        removeOrphans(Storage.stagingRoot)
    }

    private fun isStaged(download: com.ketch.DownloadModel): Boolean =
        isInDownloadStaging(Storage.stagingRoot, download.path, download.fileName)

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
