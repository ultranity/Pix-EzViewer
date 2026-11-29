package com.perol.asdpl.pixivez.networks

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import timber.log.Timber
import java.io.IOException

internal object PixivAuthErrors {
    private val json = Json { ignoreUnknownKeys = true }

    fun isAccessTokenExpired(
        code: Int,
        body: String,
    ): Boolean {
        if (code !in setOf(400, 401)) return false
        return errorText(body).any { message ->
            message.contains("invalid access token", ignoreCase = true) ||
                message.contains("access token has expired", ignoreCase = true) ||
                (
                    message.contains("oauth process", ignoreCase = true) &&
                        (
                            message.contains("access token", ignoreCase = true) ||
                                message.contains("invalid_grant", ignoreCase = true)
                        )
                )
        }
    }

    fun isRefreshTokenRejected(
        code: Int,
        body: String,
        oauthResponse: Boolean = true,
    ): Boolean {
        if (code != 400 && code != 401) return false
        return errorText(body).any { message ->
            message.contains("invalid refresh token", ignoreCase = true) ||
                (oauthResponse && message == "invalid_grant")
        }
    }

    private fun errorText(body: String): List<String> {
        val root =
            try {
                json.parseToJsonElement(body)
            } catch (_: SerializationException) {
                return emptyList()
            }
        return buildList { collectStrings(root, this) }
    }

    private fun collectStrings(
        element: JsonElement,
        result: MutableList<String>,
    ) {
        when (element) {
            is JsonObject -> element.values.forEach { collectStrings(it, result) }
            is JsonPrimitive -> if (element.isString) result += element.content
            else -> Unit
        }
    }
}

internal class AuthRefreshCoordinator {
    private val mutex = Mutex()

    suspend fun refreshIfCurrent(
        failedAuthorization: String,
        currentAuthorization: () -> String,
        refresh: suspend () -> Unit,
    ) = mutex.withLock {
        if (failedAuthorization == currentAuthorization()) refresh()
    }

    suspend fun <T> withLock(action: suspend () -> T): T = mutex.withLock { action() }
}

internal class AuthUpdateInterceptor(
    private val addAuthHeaders: (Request) -> Request,
    private val currentAuthorization: () -> String,
    private val currentAccountId: () -> Int? = { null },
    private val refreshIfCurrent: (String) -> Unit,
    private val onRefreshTokenRejected: (accountId: Int?, authorization: String) -> Unit = { _, _ -> },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val originalAccountId = currentAccountId()
        val original = addAuthHeaders(chain.request())
        val response = chain.proceed(original)
        if (response.code != 400 && response.code != 401) return response
        if (originalAccountId != currentAccountId()) return response
        val failedAuthorization = original.header("Authorization") ?: return response
        val errorBody =
            try {
                response.peekBody(64 * 1024).string()
            } catch (error: IOException) {
                response.close()
                throw error
            }
        val tokenIsCurrent = failedAuthorization == currentAuthorization()
        if (PixivAuthErrors.isRefreshTokenRejected(response.code, errorBody, oauthResponse = false)) {
            if (tokenIsCurrent) onRefreshTokenRejected(originalAccountId, failedAuthorization)
            return response
        }
        if (!PixivAuthErrors.isAccessTokenExpired(response.code, errorBody)) return response
        Timber.i("Access token rejected, refreshing: HTTP %d %s", response.code, errorBody.take(300))

        response.close()
        if (tokenIsCurrent) {
            try {
                refreshIfCurrent(failedAuthorization)
            } catch (error: Exception) {
                if (error is IOException) throw error
                throw IOException("Pixiv access token refresh failed", error)
            }
        }
        if (originalAccountId != currentAccountId()) {
            throw IOException("Active Pixiv account changed before retry")
        }
        return chain.proceed(addAuthHeaders(original))
    }
}
