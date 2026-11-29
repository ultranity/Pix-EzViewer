package com.perol.asdpl.pixivez.networks

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageDnsHostsTest {
    @Test fun mirrorHostsAreNeverMistakenForImageOrigins() {
        assertFalse(ImageDnsHosts.contains("evilpximg.net"))
        assertFalse(ImageDnsHosts.contains("pximg.net.example.org"))
        assertTrue(ImageDnsHosts.contains("I.PXIMG.NET."))
    }
}
