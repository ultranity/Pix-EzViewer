/*
 * ┌──────────────────────────────────────────────────────────────────────┐
 * │ BypassResolver —— 为 (host, rule) 选可用 endpoint:                     │
 * │   候选 IP = rule.ip(若有) ∪ DoH(host);候选 SNI = rule.sni;            │
 * │   逐个运行时探测(握手未被 RST、HTTP≠421)首个可用者,按 host 缓存 TTL。 │
 * │ 复用 API 层 DoH 客户端与 SNI 原语。                                     │
 * └──────────────────────────────────────────────────────────────────────┘
 */
package com.perol.asdpl.pixivez.networks.bypass

import com.perol.asdpl.pixivez.networks.DnsLookup
import com.perol.asdpl.pixivez.networks.DohApiDns
import com.perol.asdpl.pixivez.networks.NetworkConfig
import com.perol.asdpl.pixivez.networks.NetworkHttpClient
import com.perol.asdpl.pixivez.networks.SniMode
import com.perol.asdpl.pixivez.networks.applyLegacySni
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.InetAddress
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class Endpoint(
    val ip: InetAddress,
    val sni: SniMode,
    val frontSni: String?,
    val verify: Boolean,
)

fun interface Prober {
    fun ok(
        ip: InetAddress,
        host: String,
        sni: SniMode,
        frontSni: String?,
    ): Boolean
}

object BypassResolver {
    private const val TTL_MS = 10 * 60 * 1000L
    private val cache = ConcurrentHashMap<String, Pair<Long, Endpoint>>()
    private const val NEG_TTL_MS = 60 * 1000L // 探测全败的负缓存,避免子请求风暴重复探测
    private val negativeCache = ConcurrentHashMap<String, Long>()

    private val probeBase: OkHttpClient by lazy {
        NetworkHttpClient.root
            .newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(6, TimeUnit.SECONDS)
            .build()
    }

    /** 默认探测器:连指定 IP + 指定 SNI,HEAD 该 host,握手成功且 HTTP≠421 即可用。 */
    private val defaultProber =
        Prober { ip, host, sni, frontSni ->
            try {
                val endpoint = Endpoint(ip, sni, frontSni, NetworkConfig.current.verifyLegacy)
                probeBase
                    .newBuilder()
                    .applyEndpoint(host, endpoint)
                    .build()
                    .newCall(
                        Request
                            .Builder()
                            .url("https://$host/")
                            .head()
                            .build(),
                    ).execute()
                    .use { it.code != 421 }
            } catch (e: Exception) {
                false
            }
        }

    fun resolve(
        host: String,
        rule: BypassRule,
    ): Endpoint? {
        val now = System.currentTimeMillis()
        cache[host]?.let { (at, ep) -> if (now - at < TTL_MS) return ep }
        negativeCache[host]?.let { at -> if (now - at < NEG_TTL_MS) return null }
        val ips =
            buildList {
                rule.ip?.let { runCatching { add(InetAddress.getByName(it)) } }
                runCatching { addAll(DohApiDns.lookupPublic(host)) }
            }.distinct()
        val verify = NetworkConfig.current.verifyLegacy
        val candidates = ips.map { Endpoint(it, rule.sni, rule.frontSni, verify) }
        val ep = pick(candidates, host, defaultProber)
        if (ep != null) cache[host] = now to ep else negativeCache[host] = now
        return ep
    }

    internal fun pick(
        candidates: List<Endpoint>,
        host: String,
        prober: Prober,
    ): Endpoint? = candidates.firstOrNull { prober.ok(it.ip, host, it.sni, it.frontSni) }
}

internal fun OkHttpClient.Builder.applyEndpoint(
    host: String,
    endpoint: Endpoint,
) = apply {
    dns(DnsLookup { if (it == host) listOf(endpoint.ip) else Dns.SYSTEM.lookup(it) })
    applyLegacySni(endpoint.sni, endpoint.verify, endpoint.frontSni, accepts = { it == host })
}
