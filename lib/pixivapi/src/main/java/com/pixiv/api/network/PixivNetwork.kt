package com.pixiv.api.network

import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class PixivNetwork(
    val imageHost: String = "",
    val dns: Dns = Dns.SYSTEM,
    val proxy: Proxy? = null,
    val omitSni: Boolean = false,
) {
    init {
        if (imageHost.isNotEmpty()) checkHost(imageHost)
    }

    fun configure(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder.apply {
        dns(this@PixivNetwork.dns)
        this@PixivNetwork.proxy?.let { proxy(it) }
        if (omitSni) {
            // 禁止 OkHttp 在握手前再次设置 SNI；仍由平台信任链和 OkHttp 按原域名校验证书。
            val defaults = OkHttpClient()
            sslSocketFactory(NoSniFactory(defaults.sslSocketFactory), requireNotNull(defaults.x509TrustManager))
            connectionSpecs(listOf(ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                .supportsTlsExtensions(false).build()))
        }
    }

    companion object {
        private val hostLabel = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
        private val whitespace = Regex("\\s+")
        private val ipv4Octet = Regex("[0-9]{1,3}")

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

        fun staticDns(entries: String, fallback: Dns = Dns.SYSTEM): Dns {
            val addresses = entries.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.map { line ->
                val fields = line.split(whitespace)
                require(fields.size == 2)
                val host = checkHost(fields[0])
                val octets = fields[1].split('.')
                require(octets.size == 4 && octets.all { it.matches(ipv4Octet) && it.toInt() <= 255 })
                host to InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray())
            }.groupBy({ it.first }, { it.second })
            require(addresses.isNotEmpty())
            return object : Dns {
                override fun lookup(hostname: String) = addresses[hostname.lowercase()] ?: fallback.lookup(hostname)
            }
        }

        fun doh(endpoint: String, proxy: Proxy? = null): Dns {
            val url = endpoint.toHttpUrl()
            require(url.isHttps && url.username.isEmpty() && url.password.isEmpty() && url.fragment == null)
            val client = OkHttpClient.Builder().proxy(proxy).build()
            return DnsOverHttps.Builder().client(client).url(url).build()
        }
    }
}

internal class NoSniFactory(private val delegate: SSLSocketFactory) : SSLSocketFactory() {
    override fun getDefaultCipherSuites() = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites() = delegate.supportedCipherSuites
    override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket {
        val omit = shouldOmitSni(host)
        // Android Conscrypt 在 createSocket 时即写入 peerHostname，后续设空 serverNames 不会清除它；
        // 命中目标域名时改传 IP 字面量，阻止 Conscrypt 发送 SNI，OkHttp 仍按原域名校验证书。
        val peerHost = if (omit) socket.inetAddress?.hostAddress.orEmpty() else host
        val tls = delegate.createSocket(socket, peerHost, port, autoClose) as SSLSocket
        if (omit) {
            tls.sslParameters = tls.sslParameters.apply { serverNames = emptyList() }
        }
        return tls
    }
    override fun createSocket(host: String, port: Int) = delegate.createSocket(host, port)
    override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int) =
        delegate.createSocket(host, port, local, localPort)
    override fun createSocket(ip: InetAddress, port: Int) = delegate.createSocket(ip, port)
    override fun createSocket(ip: InetAddress, port: Int, local: InetAddress, localPort: Int) =
        delegate.createSocket(ip, port, local, localPort)

    internal companion object {
        fun shouldOmitSni(host: String): Boolean {
            val normalized = host.lowercase()
            return normalized == "pixiv.net" ||
                normalized.endsWith(".pixiv.net") ||
                normalized == "pximg.net" ||
                normalized.endsWith(".pximg.net")
        }
    }
}
