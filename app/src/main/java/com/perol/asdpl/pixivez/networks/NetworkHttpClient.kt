package com.perol.asdpl.pixivez.networks

import okhttp3.OkHttpClient

/** All app HTTP clients derive from this unconfigured connection pool and dispatcher. */
internal object NetworkHttpClient {
    val root = OkHttpClient()
}
