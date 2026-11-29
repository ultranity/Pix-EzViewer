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
    private var allTags: MutableList<BlockTagEntity>? = null
    private var allTagString: MutableSet<String>? = null
    private var allUIDs: MutableSet<Int>? = null

    fun getBlockTagString(): Set<String> = allTagString ?: runBlocking(Dispatchers.IO) { loadBlockTags() }

    suspend fun loadBlockTags(): Set<String> =
        allTagString ?: run {
            fetchAllTags()
            allTagString!!
        }

    suspend fun fetchAllTags() =
        withContext(Dispatchers.IO) {
            allTags = appDatabase.blockTagDao().getAll()
            allTagString = HashSet(allTags!!.map { it.name })
            allTags!!
        }

    suspend fun deleteBlockTag(blockTagEntity: BlockTagEntity) =
        withContext(Dispatchers.IO) {
            appDatabase.blockTagDao().delete(blockTagEntity)
            allTags?.remove(blockTagEntity)
            allTagString?.remove(blockTagEntity.name)?.apply {
                FlowEventBus.post(Event.BlockTagsChanged(allTagString!!, blockTagEntity.name, false))
            }
        }

    suspend fun insertBlockTag(blockTagEntity: BlockTagEntity) =
        withContext(Dispatchers.IO) {
            appDatabase.blockTagDao().insert(blockTagEntity)
            allTags?.add(blockTagEntity) // .name)
            allTagString?.add(blockTagEntity.name)?.apply {
                FlowEventBus.post(Event.BlockTagsChanged(allTagString!!, blockTagEntity.name, true))
            }
        }

    fun getBlockUIDs(): Set<Int> = allUIDs ?: runBlocking(Dispatchers.IO) { loadBlockUsers() }

    suspend fun loadBlockUsers(): Set<Int> = allUIDs ?: fetchAllUIDs()

    suspend fun fetchAllUIDs(): Set<Int> =
        withContext(Dispatchers.IO) {
            allUIDs = HashSet(appDatabase.blockUserDao().getAll().map { it.uid })
            allUIDs!!
        }

    suspend fun deleteBlockUser(uid: Int) =
        withContext(Dispatchers.IO) {
            appDatabase.blockUserDao().delete(BlockUserEntity(uid))
            allUIDs?.apply {
                remove(uid)
                FlowEventBus.post(Event.BlockUsersChanged(allUIDs!!, uid, false))
            }
        }

    suspend fun insertBlockUser(uid: Int) =
        withContext(Dispatchers.IO) {
            appDatabase.blockUserDao().insert(BlockUserEntity(uid))
            allUIDs?.apply {
                add(uid)
                FlowEventBus.post(Event.BlockUsersChanged(allUIDs!!, uid, true))
            }
        }

    suspend fun reloadAfterRestore() {
        fetchAllTags()
        FlowEventBus.post(Event.BlockTagsChanged(getBlockTagString()))
        FlowEventBus.post(Event.BlockUsersChanged(fetchAllUIDs()))
    }
}
