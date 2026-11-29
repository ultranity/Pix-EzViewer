/*
 * MIT License
 *
 * Copyright (c) 2020 ultranity
 * Copyright (c) 2019 Perol_Notsfsssf
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.data

import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.cache.IllustCacheRepo
import com.perol.asdpl.pixivez.data.cache.UserCacheRepo
import com.perol.asdpl.pixivez.data.dao.UserDao
import com.perol.asdpl.pixivez.data.entity.UserEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

sealed interface AccountState {
    data object Loading : AccountState

    data object LoggedOut : AccountState

    data class Ready(
        val user: UserEntity,
    ) : AccountState

    data class Failed(
        val error: Exception,
    ) : AccountState
}

internal object AppDataRepo : AccountRepository(
    AppDatabase.getInstance(PxEZApp.instance).userDao(),
    selectedIndex = { appSettings.selectedAccountIndex },
    saveSelectedIndex = { appSettings.selectedAccountIndex = it },
    onAccountChanged = { id ->
        UserCacheRepo.clear()
        IllustCacheRepo.activateAccount(id)
    },
)

internal open class AccountRepository(
    private val dao: UserDao,
    private val selectedIndex: () -> Int,
    private val saveSelectedIndex: (Int) -> Unit,
    private val onAccountChanged: (Int?) -> Unit = {},
) {
    private val mutex = Mutex()
    private val state = MutableStateFlow<AccountState>(AccountState.Loading)
    val accountState: StateFlow<AccountState> = state.asStateFlow()
    private val activeUser get() = (state.value as? AccountState.Ready)?.user

    fun isSelfPage(id: Int): Boolean = activeUser?.userid == id

    suspend fun loadLocalUser() =
        mutex.withLock {
            if (state.value is AccountState.Loading || state.value is AccountState.Failed) {
                state.value = AccountState.Loading
                readSelection()
            }
        }

    suspend fun getAllUser(): List<UserEntity> = dao.getUsers()

    suspend fun selectUser(accountId: Int) =
        write {
            val users = dao.getUsers()
            val index = users.indexOfFirst { it.Id == accountId }
            if (index >= 0) select(users, index)
        }

    suspend fun deleteAllUser() =
        write {
            dao.deleteUsers()
            saveSelectedIndex(0)
            publish(AccountState.LoggedOut)
        }

    suspend fun deleteUser(user: UserEntity) =
        write {
            val users = dao.getUsers()
            val selected = users.getOrNull(selectedIndex()) ?: users.firstOrNull()
            dao.deleteUser(user)
            val remaining = users.filterNot { it.Id == user.Id }
            val index = remaining.indexOfFirst { it.Id == selected?.Id }
            select(remaining, if (index >= 0) index else remaining.indexOfFirst { it.hasCredentials })
        }

    suspend fun insertUser(user: UserEntity) =
        write {
            val accounts = dao.getUsers()
            val index = accounts.indexOfFirst { it.userid == user.userid }
            user.Id = accounts.getOrNull(index)?.Id ?: 0
            user.Id = dao.insert(user).toInt()
            saveSelectedIndex(if (index >= 0) index else accounts.size)
            publish(AccountState.Ready(user))
        }

    suspend fun refreshUser(
        previous: UserEntity,
        user: UserEntity,
    ) = write {
        val active = activeUser
        if (active?.Id != previous.Id ||
            active.Refresh_token != previous.Refresh_token ||
            active.Authorization != previous.Authorization ||
            user.userid != previous.userid
        ) {
            throw IOException("Active Pixiv account changed during token refresh")
        }
        dao.updateUser(user)
        publish(AccountState.Ready(user))
    }

    suspend fun markLoginRequired(
        accountId: Int,
        refreshToken: String,
    ): Boolean =
        write {
            val active = activeUser
            val changed = dao.clearCredentials(accountId, refreshToken) > 0
            if (changed && active?.Id == accountId && active.Refresh_token == refreshToken) {
                publish(AccountState.LoggedOut)
                true
            } else {
                false
            }
        }

    suspend fun restoreAccounts(
        preferCurrentAccount: Boolean = true,
        importedPixivUserId: Int? = null,
        restore: suspend () -> Unit,
    ) = write {
        val preferredUserId = importedPixivUserId ?: activeUser?.userid.takeIf { preferCurrentAccount }
        restore()
        readSelection(preferredUserId, preferUsableAccount = true)
        val result = state.value
        if (result is AccountState.Failed) throw result.error
    }

    private suspend fun readSelection(
        preferredUserId: Int? = null,
        preferUsableAccount: Boolean = false,
    ) {
        val users =
            try {
                dao.getUsers()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                publish(AccountState.Failed(error))
                return
            }
        val index = users.indexOfFirst { it.userid == preferredUserId }.takeIf { it >= 0 } ?: selectedIndex()
        if (preferUsableAccount && users.getOrNull(index)?.hasCredentials != true) {
            select(users, users.indexOfFirst { it.hasCredentials })
        } else {
            select(users, index)
        }
    }

    private fun select(
        users: List<UserEntity>,
        index: Int,
    ) {
        val selectedIndex = if (index in users.indices) index else 0
        saveSelectedIndex(selectedIndex)
        val user = users.getOrNull(selectedIndex)
        publish(if (user != null && user.hasCredentials) AccountState.Ready(user) else AccountState.LoggedOut)
    }

    private val UserEntity.hasCredentials get() = Refresh_token.isNotEmpty() && Authorization.isNotEmpty()

    private fun publish(next: AccountState) {
        val previousId = activeUser?.userid
        val nextId = (next as? AccountState.Ready)?.user?.userid
        if (previousId != nextId) onAccountChanged(nextId)
        state.value = next
    }

    private suspend fun <T> write(action: suspend () -> T): T = mutex.withLock { withContext(NonCancellable) { action() } }
}
