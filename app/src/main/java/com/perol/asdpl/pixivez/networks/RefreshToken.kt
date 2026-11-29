package com.perol.asdpl.pixivez.networks

import android.util.Log
import com.perol.asdpl.pixivez.data.AppDataRepo
import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.data.model.PixivOAuthResponse
import com.perol.asdpl.pixivez.objects.Toasty
import com.perol.asdpl.pixivez.services.OAuthSecureService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import retrofit2.Call
import java.io.IOException
import java.util.Collections

sealed interface RefreshEvent {
    data object LoginRequired : RefreshEvent
}

class RefreshTokenExpiredException : IOException("Pixiv refresh token is invalid. Please log in again.")

internal class RefreshTokenEvents {
    private val source = MutableSharedFlow<RefreshEvent>(replay = 1, extraBufferCapacity = 1)
    private val rejectedCredentials = Collections.synchronizedSet(mutableSetOf<String>())
    val flow = source.asSharedFlow()

    fun isRejected(refreshToken: String) = refreshToken in rejectedCredentials

    fun loginRequired(refreshToken: String) {
        val isNewCredential = rejectedCredentials.add(refreshToken)
        if (isNewCredential) source.tryEmit(RefreshEvent.LoginRequired)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun acknowledge() {
        source.resetReplayCache()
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

        fun getInstance(): RefreshToken = instance ?: synchronized(this) {
            instance ?: RefreshToken().also { instance = it }
        }
    }

    private val coordinator = AuthRefreshCoordinator()
    private val refreshEvents = RefreshTokenEvents()
    val events = refreshEvents.flow
    private val oAuthSecureService = RestClient.retrofitOauthSecure.create(OAuthSecureService::class.java)

    suspend fun refreshToken(refreshToken: String, newToken: Boolean = false) {
        coordinator.withLock {
            refresh(refreshToken, newToken)
        }
    }

    fun refreshToken() {
        MainScope().launch {
            try {
                refreshToken(AppDataRepo.currentUser.Refresh_token)
                Toasty.tokenRefreshed()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Toasty.tokenRefreshed(error)
                Log.e("RefreshToken", "manual refresh failed", error)
            }
        }
    }

    suspend fun refreshIfCurrentAccessToken(failedAuthorization: String) {
        coordinator.refreshIfCurrent(
            failedAuthorization,
            currentAuthorization = {
                if (!AppDataRepo.userInited()) ""
                else
                AppDataRepo.currentUser.Authorization
            },
            refresh = {
                if (AppDataRepo.userInited()) {
                    val currentUser = AppDataRepo.currentUser
                    refresh(currentUser.Refresh_token, newToken = false)
                }
            },
        )
    }

    fun acknowledgeLoginRequired() {
        refreshEvents.acknowledge()
    }

    fun requireLogin() {
        if (AppDataRepo.userInited()) refreshEvents.loginRequired(AppDataRepo.currentUser.Refresh_token)
    }

    private suspend fun refresh(refreshToken: String, newToken: Boolean) {
        val currentUser = if (newToken) null else AppDataRepo.currentUser
        if (currentUser != null && refreshEvents.isRejected(refreshToken)) {
            throw RefreshTokenExpiredException()
        }
        executeOAuthRefresh(
            oAuthSecureService.postRefreshAuthTokenCall(refreshToken),
            currentUser,
            onRefreshTokenRejected = {
                if (currentUser != null && AppDataRepo.userInited() &&
                    AppDataRepo.currentUser.Authorization == currentUser.Authorization
                ) {
                    refreshEvents.loginRequired(refreshToken)
                }
            },
        ) { user ->
            if (currentUser == null) {
                AppDataRepo.insertUser(user)
            } else {
                if (!AppDataRepo.userInited() || AppDataRepo.currentUser.Id != currentUser.Id) {
                    throw IOException("Active Pixiv account changed during token refresh")
                }
                AppDataRepo.updateUser(user)
            }
        }
    }
}
