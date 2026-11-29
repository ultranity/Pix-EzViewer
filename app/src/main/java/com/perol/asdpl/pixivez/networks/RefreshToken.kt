package com.perol.asdpl.pixivez.networks

import android.util.Log
import androidx.core.content.ContextCompat
import com.perol.asdpl.pixivez.R
import com.perol.asdpl.pixivez.app.PxEZApp
import com.perol.asdpl.pixivez.data.AccountState
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.data.model.PixivOAuthResponse
import com.perol.asdpl.pixivez.networks.api.OAuthSecureService
import com.perol.asdpl.pixivez.ui.common.Toasty
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.Call
import retrofit2.HttpException
import timber.log.Timber
import java.io.IOException
import java.util.Collections

sealed interface RefreshEvent {
    data class LoginRequired(
        val accountId: Int,
        val refreshToken: String,
    ) : RefreshEvent
}

class RefreshTokenExpiredException : IOException("Pixiv refresh token is invalid. Please log in again.")

internal class RefreshTokenEvents {
    private val source = Channel<RefreshEvent.LoginRequired>(Channel.UNLIMITED)
    private val rejectedCredentials = Collections.synchronizedSet(mutableSetOf<RefreshEvent.LoginRequired>())
    val flow = source.receiveAsFlow()

    fun isRejected(
        accountId: Int,
        refreshToken: String,
    ) = RefreshEvent.LoginRequired(accountId, refreshToken) in rejectedCredentials

    fun loginRequired(
        accountId: Int,
        refreshToken: String,
    ) {
        val event = RefreshEvent.LoginRequired(accountId, refreshToken)
        if (rejectedCredentials.add(event)) source.trySend(event).getOrThrow()
    }
}

internal suspend fun executeOAuthRefresh(
    call: Call<PixivOAuthResponse>,
    currentUser: UserEntity?,
    onRefreshTokenRejected: () -> Unit,
    save: suspend (UserEntity) -> Unit,
) {
    val response = withContext(Dispatchers.IO) { call.execute() }
    if (!response.isSuccessful) {
        val errorBody = response.errorBody()?.string().orEmpty()
        val raw = response.raw()
        Timber.w(
            "OAuth refresh failed: HTTP %d %s server=%s cf-ray=%s body=%s",
            raw.code,
            raw.protocol,
            raw.header("server"),
            raw.header("cf-ray"),
            errorBody.take(300),
        )
        if (PixivAuthErrors.isRefreshTokenRejected(response.code(), errorBody)) {
            onRefreshTokenRejected()
            throw RefreshTokenExpiredException()
        }
        throw HttpException(response)
    }
    val token = requireNotNull(response.body())
    val user = token.user.toUserEntity(token.refresh_token, token.access_token)
    if (currentUser != null) user.Id = currentUser.Id
    save(user)
}

class RefreshToken private constructor() {
    companion object {
        @Volatile
        private var instance: RefreshToken? = null

        fun getInstance(): RefreshToken =
            instance ?: synchronized(this) {
                instance ?: RefreshToken().also { instance = it }
            }
    }

    private val coordinator = AuthRefreshCoordinator()
    private val refreshEvents = RefreshTokenEvents()
    val events = refreshEvents.flow
    private val oAuthSecureService = RestClient.retrofitOauthSecure.create(OAuthSecureService::class.java)

    suspend fun refreshToken(
        refreshToken: String,
        newToken: Boolean = false,
    ) {
        coordinator.withLock {
            refresh(refreshToken, newToken)
        }
    }

    fun refreshToken() {
        MainScope().launch {
            try {
                val currentUser =
                    (AppDataRepo.accountState.value as? AccountState.Ready)?.user
                        ?: throw IOException("No active Pixiv account")
                refreshToken(currentUser.Refresh_token)
                Toasty.show(R.string.refresh_token)
            } catch (error: CancellationException) {
                throw error
            } catch (_: RefreshTokenExpiredException) {
                // The application handles the login-required event.
            } catch (error: Exception) {
                val message = ContextCompat.getString(PxEZApp.instance, R.string.refresh_token_fail)
                Toasty.show("$message:${error.message}")
                Log.e("RefreshToken", "manual refresh failed", error)
            }
        }
    }

    suspend fun refreshIfCurrentAccessToken(failedAuthorization: String) {
        coordinator.refreshIfCurrent(
            failedAuthorization,
            currentAuthorization = {
                (AppDataRepo.accountState.value as? AccountState.Ready)?.user?.Authorization.orEmpty()
            },
            refresh = {
                val currentUser = (AppDataRepo.accountState.value as? AccountState.Ready)?.user
                if (currentUser?.Authorization == failedAuthorization) {
                    refresh(currentUser.Refresh_token, newToken = false, currentUser = currentUser)
                }
            },
        )
    }

    fun requireLogin(
        accountId: Int?,
        authorization: String,
    ) {
        val currentUser = (AppDataRepo.accountState.value as? AccountState.Ready)?.user
        if (accountId != null &&
            currentUser?.Id == accountId &&
            currentUser.Authorization == authorization
        ) {
            refreshEvents.loginRequired(accountId, currentUser.Refresh_token)
        }
    }

    private suspend fun refresh(
        refreshToken: String,
        newToken: Boolean,
        currentUser: UserEntity? =
            if (newToken) {
                null
            } else {
                (AppDataRepo.accountState.value as? AccountState.Ready)?.user
            },
    ) {
        if (!newToken && currentUser == null) throw IOException("No active Pixiv account")
        if (currentUser != null && currentUser.Refresh_token != refreshToken) {
            throw IOException("Active Pixiv account changed before token refresh")
        }
        if (currentUser != null && refreshEvents.isRejected(currentUser.Id, refreshToken)) {
            throw RefreshTokenExpiredException()
        }
        executeOAuthRefresh(
            oAuthSecureService.postRefreshAuthTokenCall(refreshToken),
            currentUser,
            onRefreshTokenRejected = {
                if (currentUser != null) refreshEvents.loginRequired(currentUser.Id, refreshToken)
            },
        ) { user ->
            if (currentUser == null) {
                AppDataRepo.insertUser(user)
            } else {
                AppDataRepo.refreshUser(currentUser, user)
            }
        }
    }
}
