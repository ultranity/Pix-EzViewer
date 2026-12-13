package com.perol.asdpl.pixivez.feature.settings

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AppDatabase
import com.perol.asdpl.pixivez.data.AppSettings
import com.perol.asdpl.pixivez.data.entity.BlockTagEntity
import com.perol.asdpl.pixivez.data.model.Tag
import com.perol.asdpl.pixivez.feature.illust.list.gridTestIllust
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE, application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
class BlockViewModelTest {
    @Test
    fun preloadRespectsDatabaseEditsDuringCacheRefresh() {
        val context = RuntimeEnvironment.getApplication()
        val settings = AppSettings(context.getSharedPreferences("blocks", Context.MODE_PRIVATE))
        PxEZApp.instance = PxEZApp().also { ReflectionHelpers.setField(it, "settings", settings) }
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        ReflectionHelpers.setStaticField(AppDatabase::class.java, "INSTANCE", db)
        val work = gridTestIllust().copy(tags = listOf(Tag("hidden", null)))
        try {
            runBlocking {
                assertFalse(BlockViewModel.canPreload(work))
                val previous = BlockViewModel.loadBlockUsers()
                assertFalse(BlockViewModel.canPreload(work))
                BlockViewModel.loadBlockTags()
                assertTrue(BlockViewModel.canPreload(work))
                assertFalse(BlockViewModel.canPreload(work.copy(sanity_level = settings.restrictSanity + 1)))
                coroutineScope {
                    launch { BlockViewModel.fetchAllUIDs() }
                    launch { BlockViewModel.insertBlockUser(work.user.id) }
                    launch { BlockViewModel.fetchAllTags() }
                    launch { BlockViewModel.insertBlockTag(BlockTagEntity("hidden", "")) }
                }
                assertTrue(previous.isEmpty())
                assertEquals(setOf(work.user.id), BlockViewModel.getBlockUIDs())
                assertEquals(setOf("hidden"), BlockViewModel.getBlockTagString())
                assertFalse(BlockViewModel.canPreload(work))
                BlockViewModel.deleteBlockUser(work.user.id)
                assertFalse(BlockViewModel.canPreload(work))
                BlockViewModel.deleteBlockTag(db.blockTagDao().getAll().single())
                assertTrue(BlockViewModel.canPreload(work))
            }
        } finally {
            db.close()
            ReflectionHelpers.setStaticField(AppDatabase::class.java, "INSTANCE", null)
        }
    }
}
