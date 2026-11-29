package com.perol.asdpl.pixivez.feature.download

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
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import retrofit2.HttpException
import retrofit2.Response
import timber.log.Timber
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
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
 * it keeps what it has fetched, and the next fetch of the same ZIP continues from there. The cache holds at most
 * [CACHE_LIMIT_BYTES] and drops the least recently used ZIPs beyond that.
 */
internal object UgoiraStore {
    /** Room for a few dozen 1920×1080 ZIPs; the system may clear the cache folder on its own as well. */
    const val CACHE_LIMIT_BYTES = 256L * 1024 * 1024

    private const val TAG = "Ugoira"
    private val app get() = PxEZApp.instance
    private val dir: File by lazy { File(app.cacheDir, "ugoira") }
    private val files get() = RetrofitRepository.getInstance().files
    private val metadata = LruCache<Int, UgoiraMetadataBean>(64)
    private val sizes = LruCache<String, Long>(128)
    private val states = ConcurrentHashMap<UgoiraKey, MutableStateFlow<UgoiraFetch>>()
    private val examined: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Running fetches; guarded by itself. */
    private val fetches = HashMap<UgoiraKey, Deferred<UgoiraFetch.Ready>>()

    fun state(key: UgoiraKey): StateFlow<UgoiraFetch> = flow(key).asStateFlow()

    private fun flow(key: UgoiraKey) = states.getOrPut(key) { MutableStateFlow(UgoiraFetch.Idle) }

    /** Sources of work [id] whose ZIP is complete in the cache; reads the disk. */
    fun cached(id: Int): Set<UgoiraResolution> = UgoiraResolution.entries.filterTo(mutableSetOf()) { zip(UgoiraKey(id, it)).isFile }

    /** Sources of work [id] being fetched. */
    fun fetching(id: Int): Set<UgoiraResolution> =
        synchronized(fetches) { fetches.filter { it.key.id == id && it.value.isActive }.keys.mapTo(mutableSetOf()) { it.resolution } }

    private fun zip(key: UgoiraKey) = File(dir, key.zipName)

    /**
     * Starts the fetch of [key], or joins the one running, and completes with the cached ZIP. [firstFrameUrl], the
     * work's first original frame (`…_ugoira0.jpg`), is where [UgoiraResolution.Original] frames come from.
     */
    fun load(
        key: UgoiraKey,
        firstFrameUrl: String,
    ): Deferred<UgoiraFetch.Ready> =
        synchronized(fetches) {
            fetches[key]?.takeIf { it.isActive }?.let { return it }
            val job = app.applicationScope.async(start = CoroutineStart.LAZY) { loadNow(key, firstFrameUrl) }
            fetches[key] = job
            job.invokeOnCompletion { synchronized(fetches) { if (fetches[key] === job) fetches.remove(key) } }
            job.start()
            job
        }

    /** Stops the fetch of [key]; what it fetched stays for the next one. */
    fun cancel(key: UgoiraKey) {
        synchronized(fetches) { fetches[key] }?.cancel()
    }

    /** Size of [key]'s ZIP: the cached file, or what the server reports for pixiv's ZIPs; null when unknown. */
    suspend fun size(
        key: UgoiraKey,
        firstFrameUrl: String,
    ): Long? =
        withContext(Dispatchers.IO) {
            zip(key).takeIf { it.isFile }?.let { return@withContext it.length() }
            if (key.resolution == UgoiraResolution.Original) return@withContext null
            try {
                val url = zipUrl(metadata(key.id), key.resolution)
                sizes.get(url) ?: files
                    .head(url)
                    .takeIf { it.isSuccessful }
                    ?.headers()
                    ?.get("Content-Length")
                    ?.toLongOrNull()
                    ?.also { sizes.put(url, it) }
            } catch (e: IOException) {
                Timber.tag(TAG).w(e, "Cannot read the size of %s", key)
                null
            } catch (e: HttpException) {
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

    private suspend fun loadNow(
        key: UgoiraKey,
        firstFrameUrl: String,
    ): UgoiraFetch.Ready {
        val state = flow(key)
        return try {
            val ready =
                withContext(Dispatchers.IO) {
                    cachedReady(key) ?: run {
                        state.value = UgoiraFetch.Loading(null)
                        restoreSaved(key) ?: fetch(key, firstFrameUrl) { state.value = UgoiraFetch.Loading(it) }
                    }
                }
            state.value = ready
            ready
        } catch (e: CancellationException) {
            state.value = UgoiraFetch.Idle
            throw e
        } catch (e: Exception) {
            Timber.tag(TAG).e(e, "Cannot load ugoira %s", key)
            state.value = UgoiraFetch.Failed
            Toasty.show(app.getString(R.string.ugoira_load_failed) + (e.message?.let { ": $it" } ?: ""))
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

    /** Takes a ZIP this app saved to the download folder, whose `animation.json` tells its source, into the cache. */
    private fun restoreSaved(key: UgoiraKey): UgoiraFetch.Ready? {
        val saved = FileUtil.downloadedArchive(key.id, "zip") ?: return null
        // A saved ZIP is read once per run: a file of another source does not get copied again on every miss.
        if (!examined.add(saved.toString())) return null
        dir.mkdirs()
        val copy = File(dir, "${key.id}.restore")
        try {
            Storage.openInput(saved).use { input -> copy.outputStream().use { input.copyTo(it) } }
            val animation = readAnimation(copy) ?: return null
            val source = UgoiraResolution.ofSource(animation.src) ?: return null
            val savedKey = UgoiraKey(key.id, source)
            val busy = synchronized(fetches) { savedKey != key && fetches[savedKey]?.isActive == true }
            if (busy || zip(savedKey).isFile || !copy.renameTo(zip(savedKey))) return null
            val ready = publish(savedKey, zip(savedKey), animation.frames)
            if (savedKey != key) {
                flow(savedKey).value = ready
                return null
            }
            return ready
        } catch (e: IOException) {
            Timber.tag(TAG).w(e, "Cannot read the saved ZIP of %d", key.id)
            return null
        } catch (e: SecurityException) {
            Timber.tag(TAG).w(e, "Cannot read the saved ZIP of %d", key.id)
            return null
        } finally {
            copy.delete()
        }
    }

    private suspend fun fetch(
        key: UgoiraKey,
        firstFrameUrl: String,
        progress: (Int?) -> Unit,
    ): UgoiraFetch.Ready {
        val metadata = metadata(key.id)
        dir.mkdirs()
        val part = File(dir, key.partName)
        if (key.resolution == UgoiraResolution.Original) {
            val frames = fetchFrames(firstFrameUrl, metadata.frames, part, progress)
            val packed = File(dir, "${key.zipName}.tmp")
            pack(packed, frames, firstFrameUrl) { File(part, it.file).inputStream() }
            if (!packed.renameTo(zip(key))) throw IOException("Cannot move the ugoira ZIP into the cache")
            part.deleteRecursively()
            return publish(key, zip(key), frames)
        }
        val url = zipUrl(metadata, key.resolution)
        fetchZip(url, part, progress)
        return completeZip(key, part, url, metadata.frames)
    }

    /** Fetches [url] into [part], continuing the bytes already there when the server honours the range. */
    private suspend fun fetchZip(
        url: String,
        part: File,
        progress: (Int?) -> Unit,
    ) {
        var partial = if (part.isFile) part.length() else 0L
        var response = files.getFile(url, ugoiraRangeHeader(partial))
        var resume = ugoiraResume(partial, response.code(), response.headers()["Content-Range"])
        if (resume == UgoiraResume.Restart && partial > 0) {
            response.close()
            part.delete()
            partial = 0
            response = files.getFile(url, null)
            resume = ugoiraResume(0, response.code(), response.headers()["Content-Range"])
        }
        when (resume) {
            UgoiraResume.Complete -> response.close()
            UgoiraResume.Append, UgoiraResume.Overwrite ->
                response.body()!!.use { body ->
                    val start = if (resume == UgoiraResume.Append) partial else 0L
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

    private suspend fun write(
        input: InputStream,
        target: File,
        start: Long,
        total: Long?,
        progress: (Int?) -> Unit,
    ) {
        var written = start
        var shown: Int? = -1
        FileOutputStream(target, start > 0).use { output ->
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
        progress: (Int?) -> Unit,
    ): List<FramesBean> {
        part.mkdirs()
        val extension = firstFrameUrl.substringAfterLast('.')
        val packed = frames.map { FramesBean(it.file.substringBeforeLast('.') + "." + extension, it.delay) }
        packed.forEachIndexed { index, frame ->
            val file = File(part, frame.file)
            if (!file.isFile) {
                val url = ugoiraFrameUrl(firstFrameUrl, index)
                val response = files.getFile(url, null)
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
        return publish(key, zip(key), frames)
    }

    private fun publish(
        key: UgoiraKey,
        zip: File,
        frames: List<FramesBean>,
    ): UgoiraFetch.Ready {
        zip.setLastModified(System.currentTimeMillis())
        evict(keep = key.zipName)
        return UgoiraFetch.Ready(key, zip, frames)
    }

    private fun evict(keep: String) {
        val running = synchronized(fetches) { fetches.keys.flatMap { listOf(it.zipName, it.partName) } }
        val entries =
            dir.listFiles().orEmpty().map { file ->
                UgoiraCacheFile(file.name, file.walk().filter(File::isFile).sumOf(File::length), file.lastModified())
            }
        for (name in planUgoiraEviction(entries, CACHE_LIMIT_BYTES, running.toSet() + keep)) {
            File(dir, name).deleteRecursively()
            for ((key, state) in states) {
                if (key.zipName == name && state.value is UgoiraFetch.Ready) state.value = UgoiraFetch.Idle
            }
        }
    }

    private fun Response<ResponseBody>.close() {
        body()?.close()
        errorBody()?.close()
    }
}
