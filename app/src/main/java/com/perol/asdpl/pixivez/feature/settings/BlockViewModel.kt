package com.perol.asdpl.pixivez.feature.settings

import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AppDatabase
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.entity.BlockUserEntity
import com.perol.asdpl.pixivez.util.Event
import com.perol.asdpl.pixivez.util.FlowEventBus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

object BlockViewModel {
    private val appDatabase = AppDatabase.getInstance(PxEZApp.instance)
    private val writeLock = Any()

    @Volatile
    private var allTags: List<BlockTagEntity>? = null

    @Volatile
    private var allTagString: Set<String>? = null

    @Volatile
    private var allUIDs: Set<Int>? = null

    fun getBlockTagString(): Set<String> = allTagString ?: runBlocking(Dispatchers.IO) { loadBlockTags() }

    suspend fun loadBlockTags(): Set<String> =
        allTagString ?: run {
            fetchAllTags()
            allTagString.orEmpty()
        }

    suspend fun fetchAllTags(): MutableList<BlockTagEntity> =
        withContext(Dispatchers.IO) {
            val loaded = appDatabase.blockTagDao().getAll()
            synchronized(writeLock) {
                allTags = loaded.toList()
                allTagString = loaded.mapTo(HashSet(loaded.size)) { it.name }
            }
            loaded
        }

    suspend fun deleteBlockTag(blockTagEntity: BlockTagEntity) =
        withContext(Dispatchers.IO) {
            appDatabase.blockTagDao().delete(blockTagEntity)
            val updated =
                synchronized(writeLock) {
                    allTags = allTags?.filterNot { it == blockTagEntity }
                    allTagString?.let { current ->
                        if (blockTagEntity.name in current) {
                            (current - blockTagEntity.name).also { allTagString = it }
                        } else {
                            null
                        }
                    }
                }
            if (updated != null) {
                FlowEventBus.post(Event.BlockTagsChanged(updated, blockTagEntity.name, false))
            }
        }

    suspend fun insertBlockTag(blockTagEntity: BlockTagEntity) =
        withContext(Dispatchers.IO) {
            appDatabase.blockTagDao().insert(blockTagEntity)
            val updated =
                synchronized(writeLock) {
                    allTags = allTags?.let { it + blockTagEntity }
                    allTagString?.let { current ->
                        if (blockTagEntity.name !in current) {
                            (current + blockTagEntity.name).also { allTagString = it }
                        } else {
                            null
                        }
                    }
                }
            if (updated != null) {
                FlowEventBus.post(Event.BlockTagsChanged(updated, blockTagEntity.name, true))
            }
        }

    fun getBlockUIDs(): Set<Int> = allUIDs ?: runBlocking(Dispatchers.IO) { loadBlockUsers() }

    suspend fun loadBlockUsers(): Set<Int> = allUIDs ?: fetchAllUIDs()

    suspend fun fetchAllUIDs(): Set<Int> =
        withContext(Dispatchers.IO) {
            val loaded = appDatabase.blockUserDao().getAll().mapTo(HashSet()) { it.uid }
            synchronized(writeLock) {
                allUIDs = loaded
            }
            loaded
        }

    suspend fun deleteBlockUser(uid: Int) =
        withContext(Dispatchers.IO) {
            appDatabase.blockUserDao().delete(BlockUserEntity(uid))
            val updated =
                synchronized(writeLock) {
                    allUIDs?.let { current -> (current - uid).also { allUIDs = it } }
                }
            if (updated != null) {
                FlowEventBus.post(Event.BlockUsersChanged(updated, uid, false))
            }
        }

    suspend fun insertBlockUser(uid: Int) =
        withContext(Dispatchers.IO) {
            appDatabase.blockUserDao().insert(BlockUserEntity(uid))
            val updated =
                synchronized(writeLock) {
                    allUIDs?.let { current -> (current + uid).also { allUIDs = it } }
                }
            if (updated != null) {
                FlowEventBus.post(Event.BlockUsersChanged(updated, uid, true))
            }
        }

    suspend fun reloadAfterRestore() {
        fetchAllTags()
        FlowEventBus.post(Event.BlockTagsChanged(getBlockTagString()))
        FlowEventBus.post(Event.BlockUsersChanged(fetchAllUIDs()))
    }
}
