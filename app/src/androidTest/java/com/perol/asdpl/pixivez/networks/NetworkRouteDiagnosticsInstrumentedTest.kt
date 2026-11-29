package com.perol.asdpl.pixivez.networks

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.perol.asdpl.pixivez.networks.api.client_id
import com.perol.asdpl.pixivez.networks.api.client_secret
import okhttp3.FormBody
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit

/**
 * Live route check for the Pixiv API hosts: one row per DNS × SNI mode with status, edge and
 * certificate. Opt in with -e liveNetwork true. Sends a dummy refresh token, never user credentials.
 */
@RunWith(AndroidJUnit4::class)
class NetworkRouteDiagnosticsInstrumentedTest {
    private val routes =
        listOf(
            DnsMode.SYSTEM to SniMode.ECH,
            DnsMode.DIRECT to SniMode.EMPTY,
            DnsMode.DIRECT to SniMode.REPLACE,
            DnsMode.DOH to SniMode.PLAIN,
            DnsMode.SYSTEM to SniMode.PLAIN,
        )

    @Test fun reportsEachRoute() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("liveNetwork") == "true")
        for ((dns, sni) in routes) {
            val client =
                NetworkHttpClient.root
                    .newBuilder()
                    .applyApiNetwork(dns, sni, verify = true)
                    .followRedirects(false)
                    .callTimeout(20, TimeUnit.SECONDS)
                    .build()
            val requests =
                listOf(
                    "oauth POST" to
                        Request
                            .Builder()
                            .url("https://oauth.secure.pixiv.net/auth/token")
                            .header("User-Agent", RestClient.UA)
                            .post(
                                FormBody
                                    .Builder()
                                    .add("client_id", client_id)
                                    .add("client_secret", client_secret)
                                    .add("grant_type", "refresh_token")
                                    .add("refresh_token", "diagnostic-invalid-token")
                                    .add("include_policy", "true")
                                    .build(),
                            ).build(),
                    "oauth GET" to Request.Builder().url("https://oauth.secure.pixiv.net/").build(),
                    "api GET" to Request.Builder().url("https://app-api.pixiv.net/v1/walkthrough/illusts").build(),
                )
            for ((label, request) in requests) {
                val row =
                    try {
                        client.newCall(request).execute().use { response ->
                            val cert = response.handshake?.peerCertificates?.firstOrNull() as? X509Certificate
                            val body =
                                response
                                    .peekBody(160)
                                    .string()
                                    .replace(Regex("\\s+"), " ")
                            "${response.code} ${response.protocol} server=${response.header("server")} " +
                                "cf-ray=${response.header("cf-ray")} tls=${response.handshake?.tlsVersion} " +
                                "cert=${cert?.subjectX500Principal?.name} body=$body"
                        }
                    } catch (e: Exception) {
                        "${e.javaClass.simpleName}: ${e.message}"
                    }
                Log.i(TAG, "$dns/$sni $label -> $row")
            }
        }
    }

    private companion object {
        const val TAG = "PixEzRoute"
    }
}
