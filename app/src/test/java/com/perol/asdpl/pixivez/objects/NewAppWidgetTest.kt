package com.perol.asdpl.pixivez.objects

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class NewAppWidgetTest {
    @Test
    fun failedRequestGivesNothingToShow() =
        runTest {
            assertNull(NewAppWidget.randomOrNull<Int> { throw IOException("offline") })
        }

    @Test
    fun emptyListGivesNothingToShow() =
        runTest {
            assertNull(NewAppWidget.randomOrNull { emptyList<Int>() })
        }

    @Test
    fun singleItemIsPicked() =
        runTest {
            assertEquals(1, NewAppWidget.randomOrNull { listOf(1) })
        }

    @Test
    fun cancellationIsNotSwallowed() {
        assertThrows(CancellationException::class.java) {
            runTest { NewAppWidget.randomOrNull<Int> { throw CancellationException() } }
        }
    }
}
