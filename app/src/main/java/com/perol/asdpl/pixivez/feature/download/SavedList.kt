package com.perol.asdpl.pixivez.feature.download

import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.networks.ServiceFactory.gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * A list kept as JSON in the app's files folder under [name]. Each write replaces the whole file, so a crash leaves
 * either the old list or the new one; writes run one at a time.
 */
internal class SavedList<T>(
    private val name: String,
    item: KSerializer<T>,
) {
    private val serializer = ListSerializer(item)
    private val file: File get() = File(PxEZApp.instance.filesDir, name)
    private val writes = Mutex()

    /** The saved list, or an empty one when there is none or it cannot be read. */
    suspend fun read(): List<T> =
        withContext(Dispatchers.IO) {
            try {
                if (file.isFile) gson.decodeFromString(serializer, file.readText()) else emptyList()
            } catch (e: IOException) {
                Timber.w(e, "Cannot read %s", name)
                emptyList()
            } catch (e: SerializationException) {
                Timber.w(e, "Cannot read %s", name)
                emptyList()
            }
        }

    /** Saves what [snapshot] returns when the write runs, so the latest list wins. */
    fun write(snapshot: () -> List<T>) {
        PxEZApp.instance.applicationScope.launch {
            writes.withLock {
                try {
                    val temp = File(file.path + ".tmp")
                    temp.writeText(gson.encodeToString(serializer, snapshot()))
                    if (!temp.renameTo(file)) throw IOException("Cannot replace $name")
                } catch (e: IOException) {
                    Timber.w(e, "Cannot save %s", name)
                }
            }
        }
    }
}
