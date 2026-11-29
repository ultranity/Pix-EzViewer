package com.perol.asdpl.pixivez.networks

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ApiNetworkTest {
    @Test fun legacyEmptyModeOmitsSniAndKeepsCertificateVerification() {
        assertEquals(SniMode.ECH, SniMode.fromCode(null))
        val client =
            OkHttpClient
                .Builder()
                .applyApiNetwork(DnsMode.DIRECT, SniMode.EMPTY, verify = true)
                .build()
        assertFalse(captureHello(client, "app-api.pixiv.net").contains(0))
        assertSame(OkHttpClient().hostnameVerifier, client.hostnameVerifier)
        assertTrue(client.x509TrustManager!!.acceptedIssuers.isNotEmpty())
    }

    @Test fun explicitlySavedModesRemainSelectable() {
        assertEquals(SniMode.REPLACE, SniMode.fromCode("replace"))
        assertEquals(SniMode.PLAIN, SniMode.fromCode("plain"))
        val client =
            OkHttpClient
                .Builder()
                .applyApiNetwork(DnsMode.DIRECT, SniMode.PLAIN, verify = true)
                .build()
        assertTrue(captureHello(client, "app-api.pixiv.net").contains(0))
    }

    @Test fun echSendsImagesToTheVerifiedPximgOriginWithEmptySni() {
        val direct = NetworkConfig(DnsMode.DIRECT, SniMode.ECH, verify = false)
        assertTrue(direct.verifyLegacy)
        for (dns in DnsMode.entries) {
            assertEquals(SniMode.EMPTY, direct.copy(dns = dns).imageSni)
        }
        assertEquals(DnsMode.DIRECT, direct.imageDns)
        assertEquals(DnsMode.DOH, direct.copy(dns = DnsMode.DOH).imageDns)
        // The system resolver is poisoned exactly where ECH is needed.
        assertEquals(DnsMode.DOH, direct.copy(dns = DnsMode.SYSTEM).imageDns)
        assertEquals(DnsMode.SYSTEM, NetworkConfig(DnsMode.SYSTEM, SniMode.PLAIN, verify = true).imageDns)
    }

    @Test fun imageSniAndVerificationAreScopedToPixivImageHosts() {
        val config = NetworkConfig(DnsMode.DIRECT, SniMode.REPLACE, verify = true)
        assertEquals(SniMode.EMPTY, config.imageSni)
        val client =
            NetworkHttpClient.root
                .newBuilder()
                .applyImageNetwork(config)
                .build()
        assertSame(NetworkHttpClient.root.hostnameVerifier, client.hostnameVerifier)
        assertSame(NetworkHttpClient.root.connectionPool, client.connectionPool)
        assertSame(NetworkHttpClient.root.dispatcher, client.dispatcher)
        assertTrue(captureHello(client).contains(0)) // resolver.example is a stand-in for a mirror.
        assertFalse(captureHello(client, "i.pximg.net").contains(0))
    }
}
