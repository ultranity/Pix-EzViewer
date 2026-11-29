package com.perol.asdpl.pixivez.networks

import com.perol.asdpl.pixivez.data.entity.UserEntity
import com.perol.asdpl.pixivez.networks.api.OAuthSecureService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class AuthRefreshBoundaryTest {
    @Test fun nonTokenBadRequestDoesNotRefresh() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"errors":{"system":{"message":"Bad request"}}}"""),
        )
        server.start()
        var refreshes = 0
        val response =
            client(AtomicReference("Bearer old")) { refreshes++ }
                .newCall(request(server))
                .execute()
        response.use {
            assertEquals(400, it.code)
            assertTrue(it.body!!.string().contains("Bad request"))
        }
        assertEquals(0, refreshes)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun expiredAccessTokenRefreshesAndReplaysOnce() {
        val server = MockWebServer()
        server.enqueue(tokenExpired())
        server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
        server.start()
        val authorization = AtomicReference("Bearer old")
        var refreshes = 0
        val response =
            client(authorization) {
                refreshes++
                authorization.set("Bearer new")
            }.newCall(request(server)).execute()
        response.close()
        assertEquals(1, refreshes)
        assertEquals(2, server.requestCount)
        assertEquals("Bearer old", server.takeRequest().getHeader("Authorization"))
        assertEquals("Bearer new", server.takeRequest().getHeader("Authorization"))
        server.shutdown()
    }

    @Test fun concurrentRequestsShareOneRefresh() {
        val count = 8
        val server = MockWebServer()
        val apiRequests = AtomicInteger()
        val refreshes = AtomicInteger()
        val initialRequests = CountDownLatch(count)
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    if (request.path == "/token") {
                        refreshes.incrementAndGet()
                        return MockResponse().setResponseCode(200).setBody("ok")
                    }
                    if (apiRequests.incrementAndGet() <= count) {
                        initialRequests.countDown()
                        assertTrue(initialRequests.await(5, TimeUnit.SECONDS))
                        return tokenExpired()
                    }
                    return MockResponse().setResponseCode(200).setBody("ok")
                }
            }
        server.start()
        val authorization = AtomicReference("Bearer old")
        val coordinator = AuthRefreshCoordinator()
        val dispatcher = okhttp3.Dispatcher().apply { maxRequestsPerHost = count }
        val root = OkHttpClient.Builder().dispatcher(dispatcher).build()
        val oauth = root.newBuilder().build()
        val client =
            root
                .newBuilder()
                .addInterceptor(
                    AuthUpdateInterceptor(
                        addAuthHeaders = { it.newBuilder().header("Authorization", authorization.get()).build() },
                        currentAuthorization = authorization::get,
                        refreshIfCurrent = { failed ->
                            runBlocking {
                                coordinator.refreshIfCurrent(failed, authorization::get) {
                                    oauth.newCall(request(server, "/token")).execute().use {
                                        assertTrue(it.isSuccessful)
                                    }
                                    authorization.set("Bearer new")
                                }
                            }
                        },
                    ),
                ).build()
        val completed = CountDownLatch(count)
        val failures = AtomicInteger()
        (1..count).forEach { index ->
            client.newCall(request(server, "/resource/$index")).enqueue(
                object : okhttp3.Callback {
                    override fun onFailure(
                        call: okhttp3.Call,
                        e: IOException,
                    ) {
                        failures.incrementAndGet()
                        completed.countDown()
                    }

                    override fun onResponse(
                        call: okhttp3.Call,
                        response: okhttp3.Response,
                    ) {
                        if (!response.isSuccessful) failures.incrementAndGet()
                        response.close()
                        completed.countDown()
                    }
                },
            )
        }
        try {
            assertTrue(completed.await(10, TimeUnit.SECONDS))
            assertEquals(0, failures.get())
            assertEquals(1, refreshes.get())
            assertEquals(count * 2 + 1, server.requestCount)
        } finally {
            dispatcher.executorService.shutdownNow()
            server.shutdown()
        }
    }

    @Test fun loginRequiredQueuesEachDistinctAccountCredential() =
        runBlocking {
            val events = RefreshTokenEvents()
            for (id in 1..4) {
                events.loginRequired(id, "expired")
                events.loginRequired(id, "expired")
            }

            val received = withTimeout(1_000) { events.flow.take(4).toList() }

            assertEquals((1..4).map { RefreshEvent.LoginRequired(it, "expired") }, received)
        }

    @Test fun apiRefreshTokenRejectionEmitsLoginEventWithoutRetry() {
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"errors":{"system":{"message":"Invalid refresh token"}}}"""),
        )
        server.start()
        val authorization = AtomicReference("Bearer old")
        val events = RefreshTokenEvents()
        val client =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    AuthUpdateInterceptor(
                        addAuthHeaders = { it.newBuilder().header("Authorization", authorization.get()).build() },
                        currentAuthorization = authorization::get,
                        currentAccountId = { 17 },
                        refreshIfCurrent = { throw AssertionError("must not refresh") },
                        onRefreshTokenRejected = { accountId, failedAuthorization ->
                            assertEquals(17, accountId)
                            assertEquals("Bearer old", failedAuthorization)
                            events.loginRequired(accountId!!, "refresh-17")
                        },
                    ),
                ).build()
        val response = client.newCall(request(server)).execute()
        assertEquals(401, response.code)
        response.close()
        val event = runBlocking { withTimeout(1_000) { events.flow.first() } }
        assertEquals(RefreshEvent.LoginRequired(17, "refresh-17"), event)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun rejectedTokenForPreviousAccountDoesNotInvalidateSelectedAccount() {
        val selectedAccountId = AtomicInteger(17)
        val server = MockWebServer()
        server.dispatcher =
            object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse {
                    selectedAccountId.set(18)
                    return MockResponse()
                        .setResponseCode(401)
                        .setBody("""{"errors":{"system":{"message":"Invalid refresh token"}}}""")
                }
            }
        server.start()
        val authorization = AtomicReference("Bearer old")
        var loginRequired = false
        val response =
            OkHttpClient
                .Builder()
                .addInterceptor(
                    AuthUpdateInterceptor(
                        addAuthHeaders = { it.newBuilder().header("Authorization", authorization.get()).build() },
                        currentAuthorization = authorization::get,
                        currentAccountId = selectedAccountId::get,
                        refreshIfCurrent = { throw AssertionError("must not refresh") },
                        onRefreshTokenRejected = { _, _ -> loginRequired = true },
                    ),
                ).build()
                .newCall(request(server))
                .execute()
        assertEquals(401, response.code)
        response.close()
        assertFalse(loginRequired)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun methodNotAllowedResponseIsReturnedWithoutRefresh() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(405).setBody("method not allowed"))
        server.start()
        var refreshes = 0
        val response =
            client(AtomicReference("Bearer old")) { refreshes++ }
                .newCall(request(server))
                .execute()
        assertEquals(405, response.code)
        response.close()
        assertEquals(0, refreshes)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun rejectedRefreshPublishesLoginEventWithoutRetryingEitherRequest() {
        MockWebServer().use { server ->
            server.enqueue(tokenExpired())
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"error":"invalid_grant"}"""))
            val root = OkHttpClient()
            val service =
                ServiceFactory
                    .build(server.url("/").toString(), root)
                    .create(OAuthSecureService::class.java)
            val events = RefreshTokenEvents()
            val authorization = "Bearer old"
            val refreshToken = "expired-refresh"
            val client =
                root
                    .newBuilder()
                    .addInterceptor(
                        AuthUpdateInterceptor(
                            addAuthHeaders = { it.newBuilder().header("Authorization", authorization).build() },
                            currentAuthorization = { authorization },
                            refreshIfCurrent = {
                                runBlocking {
                                    executeOAuthRefresh(
                                        service.postRefreshAuthTokenCall(refreshToken),
                                        currentUser = null,
                                        onRefreshTokenRejected = { events.loginRequired(23, refreshToken) },
                                    ) { throw AssertionError("rejected credentials must not be saved") }
                                }
                            },
                        ),
                    ).build()
            try {
                client.newCall(request(server)).execute().close()
                throw AssertionError("invalid refresh token must fail")
            } catch (_: RefreshTokenExpiredException) {
                val event = runBlocking { withTimeout(1_000) { events.flow.first() } }
                assertEquals(RefreshEvent.LoginRequired(23, refreshToken), event)
                assertTrue(events.isRejected(23, refreshToken))
                assertFalse(events.isRejected(17, refreshToken))
            }
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun refresh405PropagatesWithoutLoginEvent() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(405).setBody("method not allowed"))
        server.start()
        val service =
            ServiceFactory
                .build(server.url("/").toString(), OkHttpClient())
                .create(OAuthSecureService::class.java)
        var loginRequired = false
        try {
            runBlocking {
                executeOAuthRefresh(
                    service.postRefreshAuthTokenCall("refresh"),
                    currentUser = null,
                    onRefreshTokenRejected = { loginRequired = true },
                ) { throw AssertionError("failed refresh must not be saved") }
            }
            throw AssertionError("405 must fail")
        } catch (error: retrofit2.HttpException) {
            assertEquals(405, error.code())
        }
        assertFalse(loginRequired)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun rotatedRefreshTokenIsPassedToStorage() {
        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody(oauthSuccess()))
        server.start()
        val oldUser =
            UserEntity(
                7,
                "old",
                "old@example.com",
                false,
                0,
                "image",
                "OAuth2",
                "old-refresh",
                "Bearer old",
                9,
            )
        val service =
            ServiceFactory
                .build(server.url("/").toString(), OkHttpClient())
                .create(OAuthSecureService::class.java)
        var savedUser: UserEntity? = null
        runBlocking {
            executeOAuthRefresh(
                service.postRefreshAuthTokenCall("old-refresh"),
                currentUser = oldUser,
                onRefreshTokenRejected = {
                    throw AssertionError("successful refresh needs no login")
                },
            ) { savedUser = it }
        }
        val saved = requireNotNull(savedUser)
        assertEquals("rotated-refresh", saved.Refresh_token)
        assertEquals("Bearer fresh-access", saved.Authorization)
        assertEquals(oldUser.Id, saved.Id)
        assertEquals(1, server.requestCount)
        server.shutdown()
    }

    @Test fun onlyPixivTokenErrorMessagesTriggerRefresh() {
        assertFalse(
            PixivAuthErrors.isAccessTokenExpired(
                400,
                """{"errors":{"system":{"message":"Bad request"}}}""",
            ),
        )
        assertTrue(
            PixivAuthErrors.isAccessTokenExpired(
                401,
                """{"errors":{"system":{"message":"Invalid access token"}}}""",
            ),
        )
        assertTrue(
            PixivAuthErrors.isAccessTokenExpired(
                400,
                """{"error":{"message":"Error occurred at the OAuth process. Error Message: invalid_grant"}}""",
            ),
        )
        assertFalse(
            PixivAuthErrors.isAccessTokenExpired(
                421,
                """{"message":"Invalid access token"}""",
            ),
        )
    }

    private fun client(
        authorization: AtomicReference<String>,
        refresh: () -> Unit,
    ) = OkHttpClient
        .Builder()
        .addInterceptor(
            AuthUpdateInterceptor(
                addAuthHeaders = { it.newBuilder().header("Authorization", authorization.get()).build() },
                currentAuthorization = authorization::get,
                refreshIfCurrent = {
                    refresh()
                    authorization.set("Bearer new")
                },
            ),
        ).build()

    private fun request(
        server: MockWebServer,
        path: String = "/resource",
    ) = Request.Builder().url(server.url(path)).build()

    private fun tokenExpired() =
        MockResponse()
            .setResponseCode(401)
            .setBody("""{"has_error":true,"errors":{"system":{"message":"Invalid access token"}}}""")

    private fun oauthSuccess() =
        """{"access_token":"fresh-access","expires_in":3600,
        "token_type":"bearer","scope":null,"refresh_token":"rotated-refresh",
        "user":{"id":7,"name":"new","account":"new-account","mail_address":"new@example.com",
        "is_premium":false,"x_restrict":0,"is_mail_authorized":true,
        "profile_image_urls":{"px_16x16":null,"px_50x50":null,"px_170x170":"new-image"}}}"""
}
