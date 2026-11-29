package com.perol.asdpl.pixivez.feature.download

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.RetrofitRepository
import com.perol.asdpl.pixivez.data.model.FramesBean
import com.perol.asdpl.pixivez.data.model.UgoiraMetadataBean
import com.perol.asdpl.pixivez.data.storage.Storage
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import retrofit2.HttpException
import retrofit2.Response
import timber.log.Timber
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A ZIP of one source of a work: not fetched, being fetched, cached, or failed. */
internal sealed interface UgoiraFetch {
    data object Idle : UgoiraFetch

    /** [progress] in percent, null while the size is unknown. */
    data class Loading(
        val progress: Int?,
    ) : UgoiraFetch

    data class Ready(
        val key: UgoiraKey,
        val zip: File,
        val frames: List<FramesBean>,
    ) : UgoiraFetch

    data object Failed : UgoiraFetch
}

/**
 * The single owner of ugoira data: metadata, one ZIP per work and source in the app cache and the fetches that fill
 * them, at most one per ZIP. Every ZIP it keeps has [UGOIRA_ANIMATION_ENTRY], so play, GIF and save need no network
 * once it is complete. A fetch runs in the application scope, so it goes on after the page that started it closes;
 * it keeps what it has fetched, and the next fetch of the same ZIP continues from there when the server file is
 * unchanged. The cache holds at most [CACHE_LIMIT_BYTES] and drops the least recently used ZIPs beyond that, except
 * those leased by a player or a save.
 */
internal object UgoiraStore {
    /** Room for a few dozen 1920×1080 ZIPs; the system may clear the cache folder on its own as well. */
    const val CACHE_LIMIT_BYTES = 256L * 1024 * 1024

    private const val TAG = "Ugoira"
    private const val INFO_SUFFIX = ".info"
    private val app get() = PxEZApp.instance
    private val dir: File by lazy {
        removeLegacyCache()
        File(app.cacheDir, "ugoira")
    }
    private val files get() = RetrofitRepository.getInstance().files
    private val metadata = LruCache<Int, UgoiraMetadataBean>(64)
    private val sizes = LruCache<String, Long>(128)
    private val states = ConcurrentHashMap<UgoiraKey, MutableStateFlow<UgoiraFetch>>()
    private val examined: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Fetches by key, kept until they complete, even while cancelling. Guards [holders] and [leases] as well. */
    private val fetches = HashMap<UgoiraKey, Deferred<UgoiraFetch.Ready>>()

    /** Who waits for a key's fetch: download rows, and open detail pages ([foreground]). */
    private class Holders(
        var count: Int = 0,
        var foreground: Int = 0,
    )

    private val holders = HashMap<UgoiraKey, Holders>()

    /** ZIPs in use by a player or a save, which eviction leaves alone, by file name. */
    private val leases = HashMap<String, Int>()

    fun state(key: UgoiraKey): StateFlow<UgoiraFetch> = flow(key).asStateFlow()

    private fun flow(key: UgoiraKey) = states.getOrPut(key) { MutableStateFlow(UgoiraFetch.Idle) }

    /** Sources of work [id] whose ZIP is complete in the cache; reads the disk. */
    fun cached(id: Int): Set<UgoiraResolution> = UgoiraResolution.entries.filterTo(mutableSetOf()) { zip(UgoiraKey(id, it)).isFile }

    /**
     * [cached], after taking what was saved for [id] before into the cache: a saved ZIP, or the folder of frames old
     * versions saved one by one. Reads the disk and the download folder, and fetches the metadata to check old files.
     */
    suspend fun cachedOrSaved(
        id: Int,
        source: UgoiraSource,
    ): Set<UgoiraResolution> {
        restoreLocal(id, source, current = null)
        return cached(id)
    }

    /** The fetch states of every source of work [id], for a page that shows any fetch of the work. */
    fun workStates(id: Int): Flow<Map<UgoiraResolution, UgoiraFetch>> =
        combine(UgoiraResolution.entries.map { resolution -> state(UgoiraKey(id, resolution)).map { resolution to it } }) { it.toMap() }

    private fun zip(key: UgoiraKey) = File(dir, key.zipName)

    /**
     * Starts the fetch of [key], or joins the one running, and completes with the cached ZIP. Files saved before are
     * taken first; [UgoiraSource.firstFrameUrl] is where [UgoiraResolution.Original] frames come from. A fetch
     * that is still cancelling finishes before a new one starts, so only one writes the partial file.
     */
    fun load(
        key: UgoiraKey,
        source: UgoiraSource,
    ): Deferred<UgoiraFetch.Ready> =
        synchronized(fetches) {
            val previous = fetches[key]
            if (previous != null && !previous.isCompleted && !previous.isCancelled) return previous
            val job =
                app.applicationScope.async(start = CoroutineStart.LAZY) {
                    previous?.join()
                    loadNow(key, source, currentCoroutineContext()[Job]!!)
                }
            fetches[key] = job
            job.invokeOnCompletion { synchronized(fetches) { if (fetches[key] === job) fetches.remove(key) } }
            job.start()
            job
        }

    /** Registers interest in [key]'s fetch; [foreground] for a page that shows it and reports its failure. */
    fun hold(
        key: UgoiraKey,
        foreground: Boolean,
    ) = synchronized(fetches) {
        val entry = holders.getOrPut(key, ::Holders)
        entry.count++
        if (foreground) entry.foreground++
    }

    /**
     * Ends the interest taken with [hold]. With [cancel], the fetch stops when nobody else holds it; what it fetched
     * stays for the next one. A page that closes does not cancel: its fetch finishes in the background.
     */
    fun release(
        key: UgoiraKey,
        foreground: Boolean,
        cancel: Boolean,
    ) {
        val stop =
            synchronized(fetches) {
                val entry = holders[key] ?: return
                entry.count--
                if (foreground) entry.foreground--
                if (entry.count <= 0) holders.remove(key)
                if (cancel && entry.count <= 0) fetches[key] else null
            }
        stop?.cancel()
    }

    /** Keeps [key]'s ZIP from eviction until closed, for a player or a save that reads it. */
    fun lease(key: UgoiraKey): Closeable {
        synchronized(fetches) { leases[key.zipName] = (leases[key.zipName] ?: 0) + 1 }
        var closed = false
        return Closeable {
            synchronized(fetches) {
                if (!closed) {
                    closed = true
                    val left = (leases[key.zipName] ?: 1) - 1
                    if (left <= 0) leases.remove(key.zipName) else leases[key.zipName] = left
                }
            }
        }
    }

    /** Forgets [key]'s cached ZIP when it disappeared, such as after the system cleared the cache folder. */
    fun forgetMissing(key: UgoiraKey) {
        if (zip(key).isFile) return
        val state = flow(key)
        if (state.value is UgoiraFetch.Ready) state.value = UgoiraFetch.Idle
    }

    /** Size of [key]'s ZIP: the cached file, or what the server reports for pixiv's ZIPs; null when unknown. */
    suspend fun size(
        key: UgoiraKey,
        firstFrameUrl: String,
    ): Long? =
        withContext(Dispatchers.IO) {
            zip(key).takeIf { it.isFile }?.let { return@withContext it.length() }
            if (key.resolution == UgoiraResolution.Original) return@withContext null
            val url = ugoiraSourceUrl(key.id, firstFrameUrl, key.resolution)
            sizes.get(url)?.let { return@withContext it }
            try {
                files
                    .head(url)
                    .takeIf { it.isSuccessful }
                    ?.headers()
                    ?.get("Content-Length")
                    ?.toLongOrNull()
                    ?.also { sizes.put(url, it) }
            } catch (e: IOException) {
                Timber.tag(TAG).w(e, "Cannot read the size of %s", key)
                null
            }
        }

    suspend fun metadata(id: Int): UgoiraMetadataBean =
        metadata.get(id) ?: RetrofitRepository
            .getInstance()
            .api
            .getUgoiraMetadata(id)
            .ugoira_metadata
            .also { metadata.put(id, it) }

    /** The source of a ZIP saved in the download folder, by its [UGOIRA_ANIMATION_ENTRY]; null when it has none. */
    fun savedSource(uri: Uri): UgoiraResolution? =
        try {
            ZipInputStream(Storage.openInput(uri).buffered()).use { zip ->
                generateSequence { zip.nextEntry }
                    .firstOrNull { it.name == UGOIRA_ANIMATION_ENTRY }
                    ?.let { decodeUgoiraAnimation(zip.reader().readText()) }
                    ?.let { UgoiraResolution.ofSource(it.src) }
            }
        } catch (e: IOException) {
            Timber.tag(TAG).w(e, "Cannot read the saved ZIP %s", uri)
            null
        } catch (e: SecurityException) {
            Timber.tag(TAG).w(e, "Cannot read the saved ZIP %s", uri)
            null
        }

    private fun zipUrl(
        metadata: UgoiraMetadataBean,
        resolution: UgoiraResolution,
    ): String {
        val medium = metadata.zip_urls.medium
        return when (resolution) {
            UgoiraResolution.Medium -> medium
            UgoiraResolution.Large -> medium.replace("ugoira${UgoiraResolution.Medium.token}", "ugoira${UgoiraResolution.Large.token}")
            UgoiraResolution.Original -> throw IllegalArgumentException("Original frames have no ZIP")
        }
    }

    /** Runs a fetch as [job]; only the job that owns [key] in [fetches] publishes its state. */
    private suspend fun loadNow(
        key: UgoiraKey,
        source: UgoiraSource,
        job: Job,
    ): UgoiraFetch.Ready {
        fun publish(value: UgoiraFetch) {
            synchronized(fetches) { if (fetches[key] === job) flow(key).value = value }
        }
        return try {
            val ready =
                withContext(Dispatchers.IO) {
                    cachedReady(key) ?: run {
                        publish(UgoiraFetch.Loading(null))
                        fetch(key, source) { progress ->
                            currentCoroutineContext().ensureActive()
                            publish(UgoiraFetch.Loading(progress))
                        }
                    }
                }
            publish(ready)
            ready
        } catch (e: CancellationException) {
            publish(UgoiraFetch.Idle)
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Cannot load ugoira %s", key)
            publish(UgoiraFetch.Failed)
            // Download rows show their own failure; only an open page needs a message.
            if (synchronized(fetches) { (holders[key]?.foreground ?: 0) > 0 }) {
                Toasty.show(app.getString(R.string.ugoira_load_failed) + (e.message?.let { ": $it" } ?: ""))
            }
            throw e
        }
    }

    private fun cachedReady(key: UgoiraKey): UgoiraFetch.Ready? {
        val zip = zip(key)
        if (!zip.isFile) return null
        val animation = readAnimation(zip)
        if (animation == null) {
            zip.delete()
            return null
        }
        zip.setLastModified(System.currentTimeMillis())
        return UgoiraFetch.Ready(key, zip, animation.frames)
    }

    private fun readAnimation(zip: File): UgoiraAnimation? =
        try {
            ZipFile(zip).use { archive ->
                archive.getEntry(UGOIRA_ANIMATION_ENTRY)?.let { entry ->
                    archive.getInputStream(entry).reader().use { decodeUgoiraAnimation(it.readText()) }
                }
            }
        } catch (_: IOException) {
            null
        }

    /**
     * Takes what was saved for work [id] before into the cache, each file or folder once per run: a saved ZIP (its
     * `animation.json` names its source; one from an older version without it is checked against the metadata), or a
     * folder of frames old versions saved one by one. Local data goes in under its own source, found from the frame
     * size, unless that ZIP is cached or another fetch than [current] fills it; incomplete data is left alone.
     */
    private suspend fun restoreLocal(
        id: Int,
        source: UgoiraSource,
        current: UgoiraKey?,
    ) {
        try {
            savedZip(id, source)?.let { if (examined.add(it.toString())) restoreZip(id, source, it, current) }
            for ((folder, files) in frameFolders(id, source)) {
                if (examined.add("$id:$folder")) restoreFrames(id, source, files, current)
            }
        } catch (e: IOException) {
            Timber.tag(TAG).w(e, "Cannot read saved files of %d", id)
        } catch (e: SecurityException) {
            Timber.tag(TAG).w(e, "Cannot read saved files of %d", id)
        } catch (e: HttpException) {
            Timber.tag(TAG).w(e, "Cannot check saved files of %d", id)
        }
    }

    private fun savedZip(
        id: Int,
        source: UgoiraSource,
    ): Uri? =
        if (FileUtil.isIndexReady) {
            FileUtil.downloadedArchive(id, "zip") ?: FileUtil.downloadedUri(source.zipPath)
        } else {
            Storage.find(source.zipPath)?.takeUnless { it.isDirectory }?.uri
        }

    /** Folders that may hold old one-by-one frames: those the file index found, and the save path's own folder. */
    private fun frameFolders(
        id: Int,
        source: UgoiraSource,
    ): Map<String, Map<String, Uri>> {
        val stem = source.stem.joinToString("/")
        if (!FileUtil.isIndexReady) {
            val folder = Storage.find(source.stem)?.takeIf { it.isDirectory } ?: return emptyMap()
            return mapOf(stem to Storage.list(folder.uri).filterNot { it.isDirectory }.associate { it.name to it.uri })
        }
        return (FileUtil.ugoiraFrameFolders(id) + stem)
            .mapNotNull { folder ->
                FileUtil.filesInFolder(folder)?.takeIf { it.isNotEmpty() }?.let { folder to it }
            }.toMap()
    }

    private fun canRestore(
        key: UgoiraKey,
        current: UgoiraKey?,
    ) = !zip(key).isFile && (key == current || synchronized(fetches) { fetches[key]?.isCompleted != false })

    private fun publishRestored(
        ready: UgoiraFetch.Ready,
        current: UgoiraKey?,
    ) {
        if (ready.key != current) flow(ready.key).value = ready
    }

    private suspend fun restoreZip(
        id: Int,
        source: UgoiraSource,
        saved: Uri,
        current: UgoiraKey?,
    ) {
        dir.mkdirs()
        val copy = File(dir, "$id.restore")
        try {
            Storage.openInput(saved).use { input -> copy.outputStream().use { input.copyTo(it) } }
            val animation = readAnimation(copy)
            if (animation != null) {
                val key = UgoiraKey(id, UgoiraResolution.ofSource(animation.src) ?: return)
                if (!canRestore(key, current) || !copy.renameTo(zip(key))) return
                publishRestored(complete(key, zip(key), animation.frames), current)
                return
            }
            // An older version saved pixiv's ZIP as it came, without frame timing.
            val metadata = metadata(id).frames
            ZipFile(copy).use { archive ->
                val names =
                    archive
                        .entries()
                        .asSequence()
                        .map(ZipEntry::getName)
                        .toList()
                val files = matchUgoiraFrames(id, names, metadata) ?: return
                val size = archive.getInputStream(archive.getEntry(files.first())).use(::frameSize) ?: return
                val key = UgoiraKey(id, ugoiraResolutionOfFrames(size.first, size.second, source.width, source.height))
                if (!canRestore(key, current)) return
                val frames = localFrames(metadata, files)
                packInto(key, frames, ugoiraSourceUrl(id, source.firstFrameUrl, key.resolution)) { frame ->
                    archive.getInputStream(archive.getEntry(files[frames.indexOf(frame)]))
                }?.let { publishRestored(it, current) }
            }
        } catch (e: ZipException) {
            Timber.tag(TAG).w(e, "Saved ZIP of %d is broken", id)
        } finally {
            copy.delete()
        }
    }

    private suspend fun restoreFrames(
        id: Int,
        source: UgoiraSource,
        folder: Map<String, Uri>,
        current: UgoiraKey?,
    ) {
        val metadata = metadata(id).frames
        val files = matchUgoiraFrames(id, folder.keys, metadata) ?: return
        val size = Storage.openInput(folder.getValue(files.first())).use(::frameSize) ?: return
        val key = UgoiraKey(id, ugoiraResolutionOfFrames(size.first, size.second, source.width, source.height))
        if (!canRestore(key, current)) return
        val frames = localFrames(metadata, files)
        packInto(key, frames, ugoiraSourceUrl(id, source.firstFrameUrl, key.resolution)) { frame ->
            Storage.openInput(folder.getValue(files[frames.indexOf(frame)]))
        }?.let { publishRestored(it, current) }
    }

    /** Metadata frames named after the local files' extension, as they go into the cache ZIP. */
    private fun localFrames(
        metadata: List<FramesBean>,
        files: List<String>,
    ) = metadata.mapIndexed { index, frame ->
        FramesBean(frame.file.substringBeforeLast('.') + "." + files[index].substringAfterLast('.'), frame.delay)
    }

    private fun packInto(
        key: UgoiraKey,
        frames: List<FramesBean>,
        src: String,
        open: (FramesBean) -> InputStream,
    ): UgoiraFetch.Ready? {
        val packed = File(dir, "${key.zipName}.tmp")
        pack(packed, frames, src, open)
        if (!packed.renameTo(zip(key))) {
            packed.delete()
            return null
        }
        return complete(key, zip(key), frames)
    }

    private fun frameSize(stream: InputStream): Pair<Int, Int>? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(stream, null, bounds)
        return (bounds.outWidth to bounds.outHeight).takeIf { it.first > 0 && it.second > 0 }
    }

    private suspend fun fetch(
        key: UgoiraKey,
        source: UgoiraSource,
        progress: suspend (Int?) -> Unit,
    ): UgoiraFetch.Ready {
        val firstFrameUrl = source.firstFrameUrl
        restoreLocal(key.id, source, current = key)
        cachedReady(key)?.let { return it }
        val metadata = metadata(key.id)
        dir.mkdirs()
        val part = File(dir, key.partName)
        if (key.resolution == UgoiraResolution.Original) {
            val frames = fetchFrames(firstFrameUrl, metadata.frames, part, progress)
            val packed = File(dir, "${key.zipName}.tmp")
            pack(packed, frames, firstFrameUrl) { File(part, it.file).inputStream() }
            if (!packed.renameTo(zip(key))) throw IOException("Cannot move the ugoira ZIP into the cache")
            part.deleteRecursively()
            return complete(key, zip(key), frames)
        }
        val url = zipUrl(metadata, key.resolution)
        fetchZip(url, part, progress)
        return completeZip(key, part, url, metadata.frames)
    }

    /**
     * Fetches [url] into [part]. The bytes already there continue with a range request when they came from the same
     * URL and, by `If-Range`, the server file is unchanged; otherwise the fetch starts over without a message.
     */
    private suspend fun fetchZip(
        url: String,
        part: File,
        progress: suspend (Int?) -> Unit,
    ) {
        val infoFile = File(part.path + INFO_SUFFIX)
        val info = infoFile.takeIf { it.isFile }?.readText()?.let(::decodeUgoiraPartInfo)
        val ifRange = ugoiraIfRange(info, url)
        var partial = if (part.isFile && ifRange != null) part.length() else 0L
        var response = files.getFile(url, ugoiraRangeHeader(partial), ifRange.takeIf { partial > 0 })
        var resume = ugoiraResume(partial, response.code(), response.headers()["Content-Range"])
        if (resume == UgoiraResume.Restart && partial > 0) {
            response.close()
            partial = 0
            response = files.getFile(url, null, null)
            resume = ugoiraResume(0, response.code(), response.headers()["Content-Range"])
        }
        when (resume) {
            UgoiraResume.Complete -> response.close()
            UgoiraResume.Append, UgoiraResume.Overwrite ->
                response.body()!!.use { body ->
                    val start = if (resume == UgoiraResume.Append) partial else 0L
                    if (start == 0L) {
                        val validator = response.headers()["ETag"] ?: response.headers()["Last-Modified"]
                        infoFile.writeText(encodeUgoiraPartInfo(UgoiraPartInfo(url, validator)))
                    }
                    val total = body.contentLength().takeIf { it > 0 }?.plus(start)
                    total?.let { sizes.put(url, it) }
                    write(body.byteStream(), part, start, total, progress)
                }
            UgoiraResume.Restart, null -> {
                response.close()
                throw HttpException(response)
            }
        }
    }

    /** Writes [input] into [target] from byte [start], dropping anything after it. */
    private suspend fun write(
        input: InputStream,
        target: File,
        start: Long,
        total: Long?,
        progress: suspend (Int?) -> Unit,
    ) {
        var written = start
        var shown: Int? = -1
        RandomAccessFile(target, "rw").use { output ->
            output.setLength(start)
            output.seek(start)
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                written += read
                val percent = total?.let { (100 * written / it).toInt().coerceIn(0, 100) }
                if (percent != shown) {
                    shown = percent
                    progress(percent)
                }
            }
        }
    }

    /** Fetches every original frame into the folder [part], skipping those already there; returns the frames to pack. */
    private suspend fun fetchFrames(
        firstFrameUrl: String,
        frames: List<FramesBean>,
        part: File,
        progress: suspend (Int?) -> Unit,
    ): List<FramesBean> {
        part.mkdirs()
        val extension = firstFrameUrl.substringAfterLast('.')
        val packed = frames.map { FramesBean(it.file.substringBeforeLast('.') + "." + extension, it.delay) }
        packed.forEachIndexed { index, frame ->
            val file = File(part, frame.file)
            if (!file.isFile) {
                val response = files.getFile(ugoiraFrameUrl(firstFrameUrl, index), null, null)
                val body = response.body()
                if (!response.isSuccessful || body == null) {
                    response.close()
                    throw HttpException(response)
                }
                val temp = File(part, "${frame.file}.tmp")
                body.use { write(it.byteStream(), temp, 0, null) {} }
                if (!temp.renameTo(file)) throw IOException("Cannot keep ugoira frame ${frame.file}")
            }
            progress(100 * (index + 1) / packed.size)
        }
        return packed
    }

    /** Writes [frames], read through [open], and their [UGOIRA_ANIMATION_ENTRY] into the ZIP [target]. */
    private fun pack(
        target: File,
        frames: List<FramesBean>,
        src: String,
        open: (FramesBean) -> InputStream,
    ) {
        ZipOutputStream(FileOutputStream(target).buffered()).use { zip ->
            // Frames are JPEG or PNG already.
            zip.setLevel(Deflater.NO_COMPRESSION)
            for (frame in frames) {
                zip.putNextEntry(ZipEntry(frame.file))
                open(frame).use { it.copyTo(zip) }
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry(UGOIRA_ANIMATION_ENTRY))
            zip.write(encodeUgoiraAnimation(src, frames).toByteArray())
            zip.closeEntry()
        }
    }

    /** Repacks a fetched pixiv ZIP with [UGOIRA_ANIMATION_ENTRY], checking it against the metadata, into the cache. */
    private fun completeZip(
        key: UgoiraKey,
        part: File,
        src: String,
        frames: List<FramesBean>,
    ): UgoiraFetch.Ready {
        val packed = File(dir, "${key.zipName}.tmp")
        try {
            ZipFile(part).use { archive ->
                pack(packed, frames, src) { frame ->
                    val entry = archive.getEntry(frame.file) ?: throw ZipException("Ugoira ZIP misses ${frame.file}")
                    archive.getInputStream(entry)
                }
            }
        } catch (e: ZipException) {
            // The next fetch starts over rather than continuing a broken file.
            part.delete()
            packed.delete()
            throw IOException("Broken ugoira ZIP", e)
        }
        if (!packed.renameTo(zip(key))) throw IOException("Cannot move the ugoira ZIP into the cache")
        part.delete()
        File(part.path + INFO_SUFFIX).delete()
        return complete(key, zip(key), frames)
    }

    private fun complete(
        key: UgoiraKey,
        zip: File,
        frames: List<FramesBean>,
    ): UgoiraFetch.Ready {
        zip.setLastModified(System.currentTimeMillis())
        evict(keep = key.zipName)
        return UgoiraFetch.Ready(key, zip, frames)
    }

    private fun evict(keep: String) {
        val kept =
            synchronized(fetches) {
                fetches.keys.flatMap { listOf(it.zipName, it.partName) }.toSet() + leases.keys + keep
            }
        // A partial ZIP's info file goes with it.
        val entries =
            dir.listFiles().orEmpty().filterNot { it.name.endsWith(INFO_SUFFIX) }.map { file ->
                UgoiraCacheFile(file.name, file.walk().filter(File::isFile).sumOf(File::length), file.lastModified())
            }
        for (name in planUgoiraEviction(entries, CACHE_LIMIT_BYTES, kept)) {
            File(dir, name).deleteRecursively()
            File(dir, name + INFO_SUFFIX).delete()
            for ((key, state) in states) {
                if (key.zipName == name && state.value is UgoiraFetch.Ready) state.value = UgoiraFetch.Idle
            }
        }
    }

    /** Before this store, playback kept `<id>.zip`, `<id>.zip.tmp` and `<id>.gif` directly in the cache folder. */
    private fun removeLegacyCache() {
        val legacy = Regex("""\d+\.(zip|zip\.tmp|gif)""")
        app.cacheDir.listFiles()?.forEach { if (it.isFile && legacy.matches(it.name)) it.delete() }
    }

    private fun Response<ResponseBody>.close() {
        body()?.close()
        errorBody()?.close()
    }
}
