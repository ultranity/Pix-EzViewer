package com.perol.asdpl.pixivez.feature.settings

import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AppDatabase
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.entity.BlockUserEntity
import com.perol.asdpl.pixivez.data.model.Illust
import com.perol.asdpl.pixivez.util.Event
import com.perol.asdpl.pixivez.util.FlowEventBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object BlockViewModel {
    private val appDatabase get() = AppDatabase.getInstance(PxEZApp.instance)
    private val changes = Mutex()

    @Volatile
    private var allTagString: Set<String>? = null

    @Volatile
    private var allUIDs: Set<Int>? = null

    // Include the query in the lock so a slow startup read cannot overwrite a newer edit.
    private suspend fun <T> serialized(block: suspend () -> T): T = withContext(Dispatchers.IO) { changes.withLock { block() } }

    /** Speculative requests should neither wait for Room on the UI thread nor fetch hidden images. */
    internal fun canPreload(work: Illust): Boolean {
        val users = allUIDs ?: return false
        val tags = allTagString ?: return false
        return !work.restricted && work.user.id !in users && work.tags.none { it.name in tags }
    }

    fun getBlockTagString(): Set<String> = allTagString ?: runBlocking { loadBlockTags() }

    suspend fun loadBlockTags(): Set<String> = allTagString ?: serialized { allTagString ?: readTagNames() }

    private fun cacheTags(tags: List<BlockTagEntity>): Set<String> = tags.mapTo(HashSet(tags.size)) { it.name }.also { allTagString = it }

    private suspend fun readTagNames() = cacheTags(appDatabase.blockTagDao().getAll())

    suspend fun fetchAllTags(): MutableList<BlockTagEntity> = serialized { appDatabase.blockTagDao().getAll().also(::cacheTags) }

    suspend fun deleteBlockTag(blockTagEntity: BlockTagEntity) = changeTag(blockTagEntity, add = false)

    suspend fun insertBlockTag(blockTagEntity: BlockTagEntity) = changeTag(blockTagEntity, add = true)

    private suspend fun changeTag(
        tag: BlockTagEntity,
        add: Boolean,
    ) = serialized {
        val dao = appDatabase.blockTagDao()
        if (add) dao.insert(tag) else dao.delete(tag)
        val tags = readTagNames()
        FlowEventBus.post(Event.BlockTagsChanged(tags, tag.name, tag.name in tags))
    }

    fun getBlockUIDs(): Set<Int> = allUIDs ?: runBlocking { loadBlockUsers() }

    suspend fun loadBlockUsers(): Set<Int> = allUIDs ?: serialized { allUIDs ?: readUsers() }

    private suspend fun readUsers(): Set<Int> =
        appDatabase
            .blockUserDao()
            .getAll()
            .mapTo(LinkedHashSet()) { it.uid }
            .also { allUIDs = it }

    suspend fun fetchAllUIDs(): Set<Int> = serialized { readUsers() }

    suspend fun deleteBlockUser(uid: Int) = changeUser(uid, add = false)

    suspend fun insertBlockUser(uid: Int) = changeUser(uid, add = true)

    private suspend fun changeUser(
        uid: Int,
        add: Boolean,
    ) = serialized {
        val dao = appDatabase.blockUserDao()
        if (add) dao.insert(BlockUserEntity(uid)) else dao.delete(BlockUserEntity(uid))
        FlowEventBus.post(Event.BlockUsersChanged(readUsers(), uid, add))
    }

    suspend fun reloadAfterRestore() =
        serialized {
            FlowEventBus.post(Event.BlockTagsChanged(readTagNames()))
            FlowEventBus.post(Event.BlockUsersChanged(readUsers()))
        }
}
