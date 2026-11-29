package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.model.ProfileImageUrls
import com.perol.asdpl.pixivez.data.model.UserX
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FollowStateTest {
    @Before fun setup() = UserCacheRepo.clear()

    @After fun cleanup() = UserCacheRepo.clear()

    @Test
    fun detachedActionUpdatesCanonicalUserAndEmitsItsId() =
        runTest {
            val user = UserCacheRepo.update(23, fixture())
            val detached = fixture()
            val changes = mutableListOf<UserCacheRepo.Change>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                UserCacheRepo.changes.collect { changes.add(it) }
            }

            assertTrue(UserCacheRepo.confirmFollow(detached, true, UserCacheRepo.beginFollowMutation()))
            assertSame(user, UserCacheRepo.update(23, fixture()))

            assertTrue(user.is_followed)
            assertTrue(detached.is_followed)
            assertEquals(listOf(UserCacheRepo.Change(23, true)), changes)
        }

    @Test
    fun reversedResponsesKeepLatestConfirmedActionAndAccountChangeRejectsPendingActions() {
        val user = UserCacheRepo.update(23, fixture())
        val first = UserCacheRepo.beginFollowMutation()
        val second = UserCacheRepo.beginFollowMutation()

        assertTrue(UserCacheRepo.confirmFollow(user, false, second))
        assertFalse(UserCacheRepo.confirmFollow(user, true, first))
        assertFalse(user.is_followed)

        val pending = UserCacheRepo.beginFollowMutation()
        UserCacheRepo.clear()
        val nextAccount = UserCacheRepo.update(23, fixture())
        assertFalse(UserCacheRepo.confirmFollow(user, true, pending))
        assertFalse(nextAccount.is_followed)
    }

    @Test
    fun serverChangeEmitsItsIdWhenThereIsNoConfirmedAction() =
        runTest {
            val user = UserCacheRepo.update(23, fixture())
            val changes = mutableListOf<UserCacheRepo.Change>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                UserCacheRepo.changes.collect { changes.add(it) }
            }

            UserCacheRepo.update(23, fixture().apply { is_followed = true })

            assertTrue(user.is_followed)
            assertEquals(listOf(UserCacheRepo.Change(23, true)), changes)
        }

    private fun fixture() = UserX(23, "author", "account", ProfileImageUrls(""))
}
