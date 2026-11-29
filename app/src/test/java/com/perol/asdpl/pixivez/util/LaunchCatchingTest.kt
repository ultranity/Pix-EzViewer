package com.perol.asdpl.pixivez.util

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import kotlin.coroutines.EmptyCoroutineContext

class LaunchCatchingTest {
    @Test
    fun cancellationFromWorkIsRethrownWithoutRetryOrErrorCallback() {
        val cancellation = CancellationException("cancel work")
        var attempts = 0

        val thrown =
            assertThrows(CancellationException::class.java) {
                runTest {
                    KotlinUtil.launchCatching(
                        block = {
                            attempts++
                            throw cancellation
                        },
                        onSuccess = { _: Unit -> error("Unexpected success") },
                        onError = { error("Unexpected error callback") },
                        contextOnSuccess = EmptyCoroutineContext,
                        contextOnError = EmptyCoroutineContext,
                        retryCount = 2,
                    )
                }
            }
        assertEquals(cancellation.message, thrown.message)
        assertEquals(1, attempts)
    }

    @Test
    fun cancellationFromSuccessCallbackIsRethrownWithoutRetry() {
        val cancellation = CancellationException("cancel success callback")
        var attempts = 0

        val thrown =
            assertThrows(CancellationException::class.java) {
                runTest {
                    KotlinUtil.launchCatching(
                        block = { attempts++ },
                        onSuccess = { throw cancellation },
                        onError = { error("Unexpected error callback") },
                        contextOnSuccess = EmptyCoroutineContext,
                        contextOnError = EmptyCoroutineContext,
                        retryCount = 2,
                    )
                }
            }
        assertEquals(cancellation.message, thrown.message)
        assertEquals(1, attempts)
    }
}
