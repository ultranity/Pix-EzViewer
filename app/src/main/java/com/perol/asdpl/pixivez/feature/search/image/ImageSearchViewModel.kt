package com.perol.asdpl.pixivez.feature.search.image

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.perol.asdpl.pixivez.data.appSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.ExecutionException

internal sealed interface EngineState {
    data object Loading : EngineState

    data class Found(
        val result: EngineResult,
    ) : EngineState

    data class Failed(
        val problem: SearchProblem,
        val browserUrl: String?,
    ) : EngineState
}

internal data class ImageSearchState(
    val uri: Uri? = null,
    val unreadable: Boolean = false,
    val engines: Map<ImageSearchEngineId, EngineState> = emptyMap(),
    val expanded: Set<ImageSearchEngineId> = emptySet(),
)

internal class ImageSearchViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val mutableState = MutableStateFlow(ImageSearchState())
    val state = mutableState.asStateFlow()

    val enabledEngines get() = enabledImageSearchEngines(appSettings.disabledImageSearchEngines)
    val sauceNaoApiKey get() = appSettings.sauceNaoApiKey

    private var preparation: Job? = null
    private val requests = mutableMapOf<ImageSearchEngineId, Job>()
    private var image: SearchImage? = null

    fun search(uri: Uri) {
        preparation?.cancel()
        requests.values.forEach(Job::cancel)
        requests.clear()
        image = null
        mutableState.value = ImageSearchState(uri, engines = enabledEngines.associateWith { EngineState.Loading })
        preparation =
            viewModelScope.launch {
                image =
                    try {
                        prepareImage(uri)
                    } catch (_: IOException) {
                        ensureActive()
                        mutableState.update { it.copy(unreadable = true, engines = emptyMap()) }
                        return@launch
                    }
                enabledEngines.forEach(::runEngine)
            }
    }

    fun updateSettings(
        enabled: Set<ImageSearchEngineId>,
        key: String?,
    ) {
        val changeKey = sauceNaoApiKey != key
        val previous = enabledEngines
        val removed = previous - enabled
        val added = enabled - previous
        appSettings.disabledImageSearchEngines = (ImageSearchEngineId.entries - enabled).mapTo(mutableSetOf()) { it.name }
        appSettings.sauceNaoApiKey = key
        removed.forEach { requests.remove(it)?.cancel() }
        mutableState.update { state ->
            if (state.uri == null || state.unreadable) return@update state
            state.copy(
                engines = (state.engines - removed) + added.associateWith { EngineState.Loading },
                expanded = state.expanded - removed,
            )
        }
        added.forEach(::runEngine)
        if (changeKey && ImageSearchEngineId.SAUCE_NAO in enabled && ImageSearchEngineId.SAUCE_NAO !in added) {
            runEngine(ImageSearchEngineId.SAUCE_NAO)
        }
    }

    fun retry(id: ImageSearchEngineId) {
        if (mutableState.value.engines[id] is EngineState.Failed) runEngine(id)
    }

    fun showLowSimilarity(id: ImageSearchEngineId) {
        mutableState.update { it.copy(expanded = it.expanded + id) }
    }

    private fun runEngine(id: ImageSearchEngineId) {
        val query = image ?: return
        requests.remove(id)?.cancel()
        mutableState.update { it.copy(engines = it.engines + (id to EngineState.Loading), expanded = it.expanded - id) }
        val client =
            when (id) {
                ImageSearchEngineId.SAUCE_NAO -> SauceNaoEngine(sauceNaoApiKey)
                ImageSearchEngineId.ASCII_2D -> Ascii2dEngine
                ImageSearchEngineId.IQDB -> IqdbEngine
                ImageSearchEngineId.TRACE_MOE -> TraceMoeEngine
                ImageSearchEngineId.E_HENTAI -> EHentaiEngine
                ImageSearchEngineId.GOOGLE_LENS -> GoogleLensEngine
                ImageSearchEngineId.YANDEX -> YandexEngine
            }
        requests[id] =
            viewModelScope.launch {
                val result =
                    try {
                        EngineState.Found(withContext(Dispatchers.Default) { client.search(query).validateUrls() })
                    } catch (e: ImageSearchFailure) {
                        EngineState.Failed(e.problem, e.browserUrl?.validWebUrl())
                    } catch (_: SerializationException) {
                        EngineState.Failed(SearchProblem.INVALID_RESPONSE, null)
                    } catch (_: IOException) {
                        EngineState.Failed(SearchProblem.NETWORK, null)
                    }
                ensureActive()
                mutableState.update { it.copy(engines = it.engines + (id to result)) }
            }
    }

    private suspend fun prepareImage(uri: Uri): SearchImage =
        runInterruptible(Dispatchers.IO) {
            val glide = Glide.with(getApplication<Application>())
            val target =
                glide
                    .asBitmap()
                    .load(uri)
                    .fitCenter()
                    .disallowHardwareConfig()
                    .skipMemoryCache(true)
                    .diskCacheStrategy(DiskCacheStrategy.NONE)
                    .submit(1280, 1280)
            try {
                val bitmap = target.get()
                val out = ByteArrayOutputStream()
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)) throw IOException()
                SearchImage(out.toByteArray())
            } catch (e: ExecutionException) {
                throw IOException(e)
            } finally {
                glide.clear(target)
            }
        }
}
