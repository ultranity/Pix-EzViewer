package com.perol.asdpl.pixivez.networks

internal object ImageDnsHosts {
    fun contains(hostname: String): Boolean {
        val host = hostname.lowercase().removeSuffix(".")
        return host == "pximg.net" || host.endsWith(".pximg.net")
    }
}
