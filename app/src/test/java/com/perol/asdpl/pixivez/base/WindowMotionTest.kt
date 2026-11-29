package com.perol.asdpl.pixivez.base

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WindowMotionTest {
    @Test
    fun effectsSpringReachesBothEndpointsWithoutOvershoot() {
        val progress = springProgress(10.0)
        val samples = (0..100).map { progress(it / 100f) }

        assertEquals(0f, samples.first(), 0f)
        assertEquals(1f, samples.last(), 0f)
        assertTrue(samples.zipWithNext().all { (previous, next) -> next >= previous })
        assertTrue(progress(0.25f) > 0.5f)
    }
}
