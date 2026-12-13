package com.pixiv.api.network

import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy

data class PixivNetwork(
    val imageHost: String = "",
    val proxy: Proxy? = null,
) {
    init {
        if (imageHost.isNotEmpty()) checkHost(imageHost)
    }

    fun configure(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder.apply {
        this@PixivNetwork.proxy?.let { proxy(it) }
    }

    companion object {
        private val hostLabel = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")

        fun checkHost(host: String): String {
            require(host.length in 1..253 && host.split('.').all { label ->
                label.matches(hostLabel)
            })
            return host.lowercase()
        }

        fun proxy(type: Proxy.Type, host: String, port: Int): Proxy {
            require(port in 1..65535)
            return Proxy(type, InetSocketAddress.createUnresolved(checkHost(host), port))
        }
    }
}
