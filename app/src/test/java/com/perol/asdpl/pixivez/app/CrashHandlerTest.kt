package com.perol.asdpl.pixivez.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class CrashHandlerTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun writesExceptionWithoutMessageBeforeDelegating() {
        val directory = folder.newFolder()
        directory.resolve("other.txt").writeText("unrelated")
        val thread = Thread.currentThread()
        val error = IllegalStateException()
        var delegations = 0
        val handler =
            CrashHandler(directory) { actualThread, actualError ->
                delegations++
                assertSame(thread, actualThread)
                assertSame(error, actualError)
                val report = CrashHandler.reportFiles(directory).single().readText()
                assertTrue(report.contains("Thread: ${thread.name}"))
                assertTrue(report.contains("java.lang.IllegalStateException"))
                assertTrue(report.contains("writesExceptionWithoutMessageBeforeDelegating"))
            }

        handler.uncaughtException(thread, error)

        assertEquals(1, delegations)
    }
}
