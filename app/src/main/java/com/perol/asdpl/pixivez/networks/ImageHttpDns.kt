/*
 * MIT License
 *
 * Copyright (c) 2019 Perol_Notsfsssf
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
 * SOFTWARE
 */

package com.perol.asdpl.pixivez.networks

import com.perol.asdpl.pixivez.data.appSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.Dns
import java.net.InetAddress

object ImageHttpDns : Dns {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val defaultList =
        listOf(
            "210.140.139.133",
            "210.140.139.129",
            "210.140.139.137",
        ).map { InetAddress.getByName(it) }
    const val IP_LIST_PATTERN =
        "^((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)(,\\s*((25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?)\\.){3}(25[0-5]|2[0-4][0-9]|[01]?[0-9][0-9]?))*\$"
    val ipPattern = Regex(IP_LIST_PATTERN)
    val customIPs: List<String> get() = parseIPs(appSettings.customImageIps)
    private val customAddresses get() = customIPs.map { InetAddress.getByName(it) }

    private val resolver =
        RefreshingDns(
            upstream = DnsLookup { DohApiDns.transport.lookup(it) },
            fallback = { defaultList },
            accepts = ImageDnsHosts::contains,
            preferred = { customAddresses },
            order = { if (appSettings.shuffleImageIps) it.shuffled() else it },
            load = { host ->
                appSettings.readImageDnsCache(host)?.let { saved ->
                    val ips = parseIPs(saved.addresses).map { InetAddress.getByName(it) }
                    ips.takeIf { it.isNotEmpty() }?.let { RefreshingDns.Saved(saved.timestamp, it) }
                }
            },
            save = { host, answer ->
                appSettings.writeImageDnsCache(
                    host,
                    answer.at,
                    answer.addresses.joinToString(",") { it.hostAddress!! },
                )
            },
        )

    private val imageHosts = listOf("i.pximg.net", "s.pximg.net")

    // Settings reads a snapshot; no caller can mutate a pool used by another request.
    internal val addressList: List<InetAddress>
        get() = imageHosts.flatMap(resolver::cached).distinct()

    internal fun parseIPs(raw: String?): List<String> =
        raw
            ?.trim()
            ?.takeIf(ipPattern::matches)
            ?.split(",")
            ?.map { it.trim() }
            ?.distinct()
            .orEmpty()

    /** Expire on a real HTTPS failure, never on ICMP reachability (often blocked). */
    fun connectionFailed(host: String) {
        resolver.invalidate(host)
    }

    fun fetchIPs() {
        scope.launch {
            for (host in imageHosts) {
                resolver.invalidate(host)
                resolver.lookup(host)
            }
        }
    }

    fun lookupDirect(hostname: String): List<InetAddress> =
        if (ImageDnsHosts.contains(hostname)) {
            (customAddresses + if (appSettings.shuffleImageIps) defaultList.shuffled() else defaultList).distinct()
        } else {
            Dns.SYSTEM.lookup(hostname)
        }

    override fun lookup(hostname: String): List<InetAddress> = resolver.lookup(hostname)
}
