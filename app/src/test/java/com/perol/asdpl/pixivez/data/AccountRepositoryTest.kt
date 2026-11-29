package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.data.dao.UserDao
import com.perol.asdpl.pixivez.data.entity.UserEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class AccountRepositoryTest {
    private val dao = TestUserDao()
    private var selectedIndex = 0
    private val accountChanges = mutableListOf<Int?>()
    private val repo =
        AccountRepository(dao, { selectedIndex }, { selectedIndex = it }) {
            accountChanges.add(it)
        }

    @Test fun newSubscriberAfterLogoutReceivesLoggedOut() =
        runTest {
            dao.insert(account(1))
            assertSame(AccountState.Loading, repo.accountState.first())
            repo.loadLocalUser()
            assertEquals(1, activeUser().userid)

            repo.deleteAllUser()
            repo.loadLocalUser()

            assertSame(AccountState.LoggedOut, repo.accountState.first())
            assertEquals(emptyList<UserEntity>(), dao.getUsers())
            assertEquals(listOf(1, null), accountChanges)
        }

    @Test fun coldStartWithoutAccountsIsLoggedOut() =
        runTest {
            repo.loadLocalUser()
            assertSame(AccountState.LoggedOut, repo.accountState.first())
        }

    @Test fun readFailureIsRetried() =
        runTest {
            val error = IOException("Database unavailable")
            dao.readFailure = error
            repo.loadLocalUser()
            assertSame(error, (repo.accountState.first() as AccountState.Failed).error)

            dao.readFailure = null
            dao.insert(account(1))
            repo.loadLocalUser()

            assertEquals(1, activeUser().userid)
        }

    @Test fun loginSwitchAndDeleteKeepSelectionUntilLastAccountIsRemoved() =
        runTest {
            repo.insertUser(account(1))
            repo.insertUser(account(2))
            assertEquals(2, activeUser().userid)
            assertEquals(1, selectedIndex)
            repo.selectUser(1)
            assertEquals(1, activeUser().userid)
            repo.selectUser(2)

            repo.deleteUser(dao.getUsers().first())
            assertEquals(2, activeUser().userid)
            assertEquals(0, selectedIndex)

            repo.deleteUser(activeUser())
            assertSame(AccountState.LoggedOut, repo.accountState.first())
        }

    @Test fun rejectedCredentialsStayLoggedOutAfterReloadAndReloginReusesAccount() =
        runTest {
            repo.insertUser(account(1))
            val expired = activeUser()
            assertTrue(repo.markLoginRequired(expired.Id, expired.Refresh_token))
            assertSame(AccountState.LoggedOut, repo.accountState.first())
            val saved = dao.getUsers().single()
            assertEquals(expired.username, saved.username)
            assertEquals("", saved.Authorization)
            assertEquals("", saved.Refresh_token)

            val restartedRepo = AccountRepository(dao, { selectedIndex }, { selectedIndex = it })
            restartedRepo.loadLocalUser()
            assertSame(AccountState.LoggedOut, restartedRepo.accountState.first())

            restartedRepo.insertUser(account(1, "new"))
            val signedIn = (restartedRepo.accountState.value as AccountState.Ready).user
            assertEquals(expired.Id, signedIn.Id)
            assertEquals("new", signedIn.Refresh_token)
            assertEquals(1, dao.getUsers().size)
        }

    @Test fun tokenEventsAndResultsDoNotReplaceNewerCredentialsOrAnotherAccount() =
        runTest {
            repo.insertUser(account(1))
            val previous = activeUser()
            val refreshed = account(1, "new").apply { Id = previous.Id }
            repo.refreshUser(previous, refreshed)
            assertSame(refreshed, activeUser())
            assertFalse(repo.markLoginRequired(previous.Id, previous.Refresh_token))
            assertSame(refreshed, activeUser())

            repo.insertUser(account(2))
            try {
                repo.refreshUser(refreshed, account(1, "outdated").apply { Id = previous.Id })
                fail("A refresh for an inactive account must not replace the active account")
            } catch (expected: IOException) {
                assertEquals(2, activeUser().userid)
            }
            assertFalse(repo.markLoginRequired(refreshed.Id, refreshed.Refresh_token))
            assertEquals("", dao.getUsers().first().Authorization)
            assertEquals(2, activeUser().userid)
        }

    @Test fun restoreUpdatesSelectedProfile() =
        runTest {
            repo.insertUser(account(1))
            val updated =
                account(1).apply {
                    Id = activeUser().Id
                    username = "Imported name"
                    userimage = "imported-avatar"
                }

            repo.restoreAccounts { dao.insert(updated) }

            assertEquals("Imported name", activeUser().username)
            assertEquals("imported-avatar", activeUser().userimage)
            assertEquals(listOf(1), accountChanges)
        }

    @Test fun restoreSelectsImportedPixivAccountEvenIfLocalOrderDiffers() =
        runTest {
            repo.insertUser(account(42))

            repo.restoreAccounts(preferCurrentAccount = false, importedPixivUserId = 7) {
                dao.insert(account(7))
                selectedIndex = 0
            }

            assertEquals(7, activeUser().userid)
            assertEquals(1, selectedIndex)
        }

    private fun activeUser() = (repo.accountState.value as AccountState.Ready).user

    private fun account(
        id: Int,
        token: String = "token-$id",
    ) = UserEntity(id, "User $id", "", false, 0, "", "OAuth2", token, "Bearer $token")

    private class TestUserDao : UserDao {
        private val users = sortedMapOf<Int, UserEntity>()
        private var nextId = 1
        var readFailure: IOException? = null

        override suspend fun getUsers(): List<UserEntity> {
            readFailure?.let { throw it }
            return users.values.toList()
        }

        override suspend fun insert(query: UserEntity): Long {
            val id = if (query.Id == 0) nextId++ else query.Id
            query.Id = id
            users[id] = query
            return id.toLong()
        }

        override suspend fun updateUser(query: UserEntity) {
            users[query.Id] = query
        }

        override suspend fun clearCredentials(
            id: Int,
            refreshToken: String,
        ): Int {
            val user = users[id] ?: return 0
            if (user.Refresh_token != refreshToken) return 0
            users[id] =
                UserEntity(
                    user.userid,
                    user.username,
                    user.useremail,
                    user.ispro,
                    user.x_restrict,
                    user.userimage,
                    user.Device_token,
                    "",
                    "",
                    user.Id,
                )
            return 1
        }

        override suspend fun deleteUser(query: UserEntity) {
            users.remove(query.Id)
        }

        override suspend fun deleteUsers() {
            users.clear()
        }
    }
}
