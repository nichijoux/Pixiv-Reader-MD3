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
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class PixivNetwork(
    val imageHost: String = "",
    val dns: Dns = Dns.SYSTEM,
    val proxy: Proxy? = null,
    val omitSni: Boolean = false,
    val fragmentTls: Boolean = false,
) {
    init {
        if (imageHost.isNotEmpty()) checkHost(imageHost)
    }

    fun configure(builder: OkHttpClient.Builder): OkHttpClient.Builder = builder.apply {
        dns(this@PixivNetwork.dns)
        this@PixivNetwork.proxy?.let { proxy(it) }
        if (fragmentTls) {
            socketFactory(TlsFragmentingSocketFactory(NoSniFactory::isPixivFamilyHost))
        }
        if (omitSni) {
            // 禁止 OkHttp 在握手前再次设置 SNI；仍由平台信任链和 OkHttp 按原域名校验证书。
            // 免代理直连（同时开启分片与省略 SNI）时，仅图床省略 SNI，Pixiv 接口保留 SNI 走 TLS 分片。
            val omitPredicate: (String) -> Boolean =
                if (fragmentTls) NoSniFactory::isPximgHost else NoSniFactory::isPixivFamilyHost
            val defaults = OkHttpClient()
            sslSocketFactory(
                NoSniFactory(defaults.sslSocketFactory, omitPredicate),
                requireNotNull(defaults.x509TrustManager),
            )
            connectionSpecs(listOf(ConnectionSpec.Builder(ConnectionSpec.MODERN_TLS)
                .supportsTlsExtensions(false).build()))
        }
    }

    companion object {
        private val hostLabel = Regex("[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?")
        private val whitespace = Regex("\\s+")
        private val ipv4Octet = Regex("[0-9]{1,3}")
        private const val BYPASS_DOH_ENDPOINT = "https://doh.pub/dns-query"
        private const val BYPASS_CACHE_TTL_MS = 10L * 60L * 1000L

        private val pximgDirectAddresses by lazy {
            listOf("210.140.139.133", "210.140.139.134", "210.140.139.137").map(::parseIpv4)
        }
        private val pixivApiFallbackAddresses by lazy {
            listOf("104.18.42.239", "172.64.145.17").map(::parseIpv4)
        }
        private val dohBootstrapAddresses by lazy {
            listOf("1.12.12.12", "120.53.53.53").map(::parseIpv4)
        }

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
                host to parseIpv4(fields[1])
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

        /**
         * 轻量免代理直连解析：图床直连 Pixiv 自有机房 IP；Pixiv 接口经国内 DoH 解析 Cloudflare 真实 IP
         * 并缓存 10 分钟，DoH 不可用时回退内置 Cloudflare IP。
         */
        fun directBypassDns(proxy: Proxy? = Proxy.NO_PROXY, fallback: Dns = Dns.SYSTEM): Dns {
            val dohClient = OkHttpClient.Builder()
                .proxy(proxy)
                .callTimeout(4, TimeUnit.SECONDS)
                .build()
            val doh = DnsOverHttps.Builder()
                .client(dohClient)
                .url(BYPASS_DOH_ENDPOINT.toHttpUrl())
                .bootstrapDnsHosts(dohBootstrapAddresses)
                .includeIPv6(false)
                .build()
            return DirectBypassDns(doh = doh, fallback = fallback)
        }

        private fun parseIpv4(address: String): InetAddress {
            val octets = address.split('.')
            require(octets.size == 4 && octets.all { it.matches(ipv4Octet) && it.toInt() <= 255 })
            return InetAddress.getByAddress(octets.map { it.toInt().toByte() }.toByteArray())
        }

        private class DirectBypassDns(
            private val doh: Dns,
            private val fallback: Dns,
        ) : Dns {
            private data class CacheEntry(val addresses: List<InetAddress>, val expiresAtMs: Long)
            private val cache = ConcurrentHashMap<String, CacheEntry>()

            override fun lookup(hostname: String): List<InetAddress> {
                val host = hostname.lowercase()
                if (host == "i.pximg.net" || host == "s.pximg.net") {
                    return pximgDirectAddresses
                }
                if (!NoSniFactory.isPixivHost(host)) {
                    return fallback.lookup(hostname)
                }
                val now = System.currentTimeMillis()
                cache[host]?.takeIf { it.expiresAtMs > now }?.let { return it.addresses }
                val resolved = runCatching { doh.lookup(host) }.getOrNull()?.takeIf { it.isNotEmpty() }
                if (resolved != null) {
                    cache[host] = CacheEntry(resolved, now + BYPASS_CACHE_TTL_MS)
                    return resolved
                }
                if (host == "app-api.pixiv.net" || host == "oauth.secure.pixiv.net") {
                    return pixivApiFallbackAddresses
                }
                return fallback.lookup(hostname).ifEmpty { throw UnknownHostException(hostname) }
            }
        }
    }
}

internal class NoSniFactory(
    private val delegate: SSLSocketFactory,
    private val shouldOmitHost: (String) -> Boolean = ::isPixivFamilyHost,
) : SSLSocketFactory() {
    override fun getDefaultCipherSuites() = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites() = delegate.supportedCipherSuites
    override fun createSocket(socket: Socket, host: String, port: Int, autoClose: Boolean): Socket {
        val omit = shouldOmitHost(host)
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
        fun isPixivHost(host: String): Boolean {
            val normalized = host.lowercase()
            return normalized == "pixiv.net" || normalized.endsWith(".pixiv.net")
        }

        fun isPximgHost(host: String): Boolean {
            val normalized = host.lowercase()
            return normalized == "pximg.net" || normalized.endsWith(".pximg.net")
        }

        fun isPixivFamilyHost(host: String): Boolean = isPixivHost(host) || isPximgHost(host)
    }
}
