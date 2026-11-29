package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.model.IllustX
import com.perol.asdpl.pixivez.data.model.MergeMetaIllustSerializer
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.UserX
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookmarkStateTest {
    private val id = -128

    @Before fun setup() = IllustCacheRepo.clear()

    @After fun cleanup() = IllustCacheRepo.clear()

    private fun confirm(
        item: IllustX,
        value: Boolean,
    ) {
        // Same entry point as the successful InteractionUtil callback.
        IllustCacheRepo.confirmBookmark(item, value, IllustCacheRepo.beginBookmarkMutation())
    }

    private fun fixture() =
        IllustX(
            id = id,
            title = "probe",
            type = "illust",
            caption = "",
            restrict = 0,
            user = UserX(-128, "probe", "probe", ProfileImageUrls("")),
            tags = emptyList(),
            tools = emptyList(),
            create_date = "",
            page_count = 1,
            width = 1,
            height = 1,
            sanity_level = 2,
            x_restrict = 0,
            series = null,
            meta = emptyList(),
            total_view = 0,
            total_bookmarks = 0,
            visible = true,
            is_muted = false,
            illust_ai_type = 0,
            illust_book_style = 0,
        )

    private fun response(item: IllustX): String =
        """{
      "id":-128,"title":"probe","type":"illust","caption":"","restrict":0,
      "user":{"id":-128,"name":"probe","account":"probe","profile_image_urls":{"medium":""}},
      "tags":[],"tools":[],"create_date":"","page_count":1,"width":1,"height":1,
      "sanity_level":2,"x_restrict":0,"series":null,"total_view":0,"total_bookmarks":0,
      "visible":true,"is_muted":false,"illust_ai_type":0,"illust_book_style":0,
      "is_bookmarked":${item.is_bookmarked},"meta_pages":[],
      "meta_single_page":{"original_image_url":""},
      "image_urls":{"large":"","medium":"","square_medium":""}
    }"""

    @Test fun bookmarkEventReachesBothSubscribedScreens() =
        runTest {
            val current = IllustCacheRepo.update(id, fixture())
            val first = mutableListOf<IllustCacheRepo.Change>()
            val second = mutableListOf<IllustCacheRepo.Change>()
            val dispatcher = UnconfinedTestDispatcher(testScheduler)
            backgroundScope.launch(dispatcher) { IllustCacheRepo.changes.collect { first.add(it) } }
            backgroundScope.launch(dispatcher) { IllustCacheRepo.changes.collect { second.add(it) } }

            confirm(current, true)
            val resolved = IllustCacheRepo.update(id, fixture())

            assertSame(current, resolved)
            assertTrue(current.is_bookmarked)
            assertEquals(listOf(IllustCacheRepo.Change(id, true)), first)
            assertEquals(first, second)
        }

    @Test fun delayedSerializedSnapshotCannotOverwriteSuccessfulBookmark() {
        val current = IllustCacheRepo.update(id, fixture())
        val staleResponse = response(fixture())
        confirm(current, true)
        val resolved = Json.decodeFromString(MergeMetaIllustSerializer, staleResponse)
        assertSame(current, resolved)
        assertTrue(current.is_bookmarked)
    }

    @Test fun staleTrueSnapshotCannotResurrectSuccessfulUnbookmark() {
        val current = IllustCacheRepo.update(id, fixture())
        confirm(current, true)
        val staleResponse = response(current)
        confirm(current, false)
        val resolved = Json.decodeFromString(MergeMetaIllustSerializer, staleResponse)
        assertSame(current, resolved)
        assertFalse(current.is_bookmarked)
    }

    @Test fun mutationOnDetachedInstanceUpdatesCanonicalAndEmitsItsId() =
        runTest {
            val canonical = IllustCacheRepo.update(id, fixture())
            val detached = fixture()
            val events = mutableListOf<IllustCacheRepo.Change>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                IllustCacheRepo.changes.collect { events.add(it) }
            }

            confirm(detached, true)

            assertTrue(canonical.is_bookmarked)
            assertTrue(detached.is_bookmarked)
            assertEquals(listOf(IllustCacheRepo.Change(id, true)), events)
        }

    @Test fun staleSuccessCannotOverrideNewerSuccessfulAction() {
        val item = IllustCacheRepo.update(id, fixture())
        val first = IllustCacheRepo.beginBookmarkMutation()
        val second = IllustCacheRepo.beginBookmarkMutation()
        assertTrue(IllustCacheRepo.confirmBookmark(item, false, second))
        assertFalse(IllustCacheRepo.confirmBookmark(item, true, first))
        assertFalse(item.is_bookmarked)
    }

    @Test fun failedActionDoesNotProtectUnconfirmedState() {
        val item = IllustCacheRepo.update(id, fixture())
        IllustCacheRepo.beginBookmarkMutation() // no successful callback
        val remote = fixture().apply { is_bookmarked = true }
        IllustCacheRepo.update(id, remote)
        assertTrue(item.is_bookmarked)
    }

    @Test fun accountSwitchClearsStateAndRejectsLateCallback() {
        IllustCacheRepo.activateAccount(1)
        val item = IllustCacheRepo.update(id, fixture())
        confirm(item, true)
        val pending = IllustCacheRepo.beginBookmarkMutation()
        IllustCacheRepo.activateAccount(2)
        val otherAccount = IllustCacheRepo.update(id, fixture())
        assertNotSame(item, otherAccount)
        assertEquals(listOf(otherAccount), IllustCacheRepo.getAll())
        assertFalse(otherAccount.is_bookmarked)
        assertFalse(IllustCacheRepo.confirmBookmark(item, true, pending))
        assertFalse(otherAccount.is_bookmarked)
    }

    @Test fun sameAccountTokenRefreshDoesNotLoseConfirmedState() {
        IllustCacheRepo.activateAccount(1)
        val item = IllustCacheRepo.update(id, fixture())
        confirm(item, true)
        IllustCacheRepo.activateAccount(1)
        assertTrue(IllustCacheRepo.update(id, fixture()).is_bookmarked)
    }

    @Test fun rapidChangesEmitInOrderAndCacheKeepsLatestValue() =
        runTest {
            val item = IllustCacheRepo.update(id, fixture())
            val events = mutableListOf<IllustCacheRepo.Change>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                IllustCacheRepo.changes.collect { events.add(it) }
            }

            confirm(item, true)
            confirm(item, false)

            assertEquals(listOf(IllustCacheRepo.Change(id, true), IllustCacheRepo.Change(id, false)), events)
            assertFalse(item.is_bookmarked)
        }
}
