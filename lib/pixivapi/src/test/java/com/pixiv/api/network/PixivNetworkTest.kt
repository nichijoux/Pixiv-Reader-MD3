package com.pixiv.api.network

import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLSocketFactory
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class PixivNetworkTest {
    private fun intercepted(url: String): Request {
        val client = OkHttpClient.Builder().addInterceptor(ImageInterceptor("mirror.example"))
            .addInterceptor { chain ->
                Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK").body("".toResponseBody()).build()
            }.build()
        val request = Request.Builder().url(url).header("Range", "bytes=30-")
            .header("Cookie", "private").header("Authorization", "secret").build()
        return client.newCall(request).execute().use { it.request }
    }

    @Test
    fun mirrorIsExactAndPreservesEncodedPathAndRange() {
        val request = intercepted("https://i.pximg.net/img/a%20b?sig=a%2Fb")
        assertEquals("https://mirror.example/img/a%20b?sig=a%2Fb", request.url.toString())
        assertEquals("https://app-api.pixiv.net/", request.header("Referer"))
        assertEquals("bytes=30-", request.header("Range"))
        assertNull(request.header("Authorization"))
        assertNull(request.header("Cookie"))
        val comic = intercepted("https://public-img-comic.pximg.net/a")
        assertEquals("public-img-comic.pximg.net", comic.url.host)
        assertEquals("https://comic.pixiv.net/", comic.header("Referer"))
        assertNull(intercepted("https://i.pximg.net.example/a").header("Referer"))
    }

    @Test
    fun staticDnsFallsBackOnlyForUnlistedHosts() {
        val fallback = object : Dns {
            override fun lookup(hostname: String) = listOf(InetAddress.getLoopbackAddress())
        }
        val dns = PixivNetwork.staticDns("a.example 192.0.2.1\nA.example 192.0.2.2", fallback)
        assertEquals(listOf("192.0.2.1", "192.0.2.2"), dns.lookup("a.example").map { it.hostAddress })
        assertEquals(fallback.lookup("other"), dns.lookup("other"))
        assertTrue(runCatching { PixivNetwork.staticDns("a.example 999.0.0.1") }.isFailure)
        assertTrue(runCatching { PixivNetwork(imageHost = "https://host/path") }.isFailure)
        assertTrue(runCatching { PixivNetwork.doh("http://dns.example/dns-query") }.isFailure)
    }

    @Test
    fun sniIsOptionalAndScopedToPixiv() {
        assertTrue(clientHello("i.pximg.net", false).contains("i.pximg.net"))
        assertFalse(clientHello("i.pximg.net", true).contains("i.pximg.net"))
        assertFalse(clientHello("pixiv.net", true).contains("pixiv.net"))
        assertTrue(clientHello("mirror.example", true).contains("mirror.example"))
    }

    @Test
    fun noSniFactoryPassesPeerIpInsteadOfPixivHostnameToDelegate() {
        val observedHosts = mutableListOf<String>()
        val realDelegate = OkHttpClient().sslSocketFactory
        val recordingDelegate = object : SSLSocketFactory() {
            override fun getDefaultCipherSuites() = realDelegate.defaultCipherSuites
            override fun getSupportedCipherSuites() = realDelegate.supportedCipherSuites
            override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket {
                observedHosts += host
                return realDelegate.createSocket(s, host, port, autoClose)
            }
            override fun createSocket(host: String, port: Int) = realDelegate.createSocket(host, port)
            override fun createSocket(host: String, port: Int, local: InetAddress, localPort: Int) =
                realDelegate.createSocket(host, port, local, localPort)
            override fun createSocket(host: InetAddress, port: Int) = realDelegate.createSocket(host, port)
            override fun createSocket(addr: InetAddress, port: Int, local: InetAddress, localPort: Int) =
                realDelegate.createSocket(addr, port, local, localPort)
        }
        val factory = NoSniFactory(recordingDelegate)
        ServerSocket(0, 2, InetAddress.getByName("127.0.0.1")).use { server ->
            Socket("127.0.0.1", server.localPort).use { raw ->
                factory.createSocket(raw, "app-api.pixiv.net", server.localPort, false)
            }
            Socket("127.0.0.1", server.localPort).use { raw ->
                factory.createSocket(raw, "mirror.example", server.localPort, false)
            }
        }
        assertEquals(listOf("127.0.0.1", "mirror.example"), observedHosts)
    }

    @Test
    fun fragmentTlsSplitsPixivApiSniAcrossRecordsWhileOmittingPximgSni() {
        val apiRecords = clientHelloRecords("app-api.pixiv.net", omitSni = true, fragmentTls = true)
        assertTrue("Expected ClientHello to be split into multiple TLS records, got ${apiRecords.size}", apiRecords.size >= 4)
        assertTrue(apiRecords.none { String(it, Charsets.ISO_8859_1).contains("app-api.pixiv.net") })
        val reassembledPayload = apiRecords.joinToString("") { String(it, Charsets.ISO_8859_1) }
        assertTrue(reassembledPayload.contains("app-api.pixiv.net"))

        val pximgRecords = clientHelloRecords("i.pximg.net", omitSni = true, fragmentTls = true)
        assertEquals(1, pximgRecords.size)
        assertFalse(String(pximgRecords.single(), Charsets.ISO_8859_1).contains("i.pximg.net"))

        val mirrorRecords = clientHelloRecords("mirror.example", omitSni = true, fragmentTls = true)
        assertEquals(1, mirrorRecords.size)
        assertTrue(String(mirrorRecords.single(), Charsets.ISO_8859_1).contains("mirror.example"))
    }

    @Test
    fun directBypassDnsResolvesPximgDirectlyWithoutSystemLookup() {
        val fallback = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> = error("should not hit fallback for $hostname")
        }
        val dns = PixivNetwork.directBypassDns(fallback = fallback)
        assertEquals(
            listOf("210.140.139.133", "210.140.139.134", "210.140.139.137"),
            dns.lookup("i.pximg.net").map { it.hostAddress },
        )
        assertEquals(
            listOf("210.140.139.133", "210.140.139.134", "210.140.139.137"),
            dns.lookup("s.pximg.net").map { it.hostAddress },
        )
    }

    private fun clientHello(host: String, omitSni: Boolean): String =
        clientHelloRecords(host, omitSni = omitSni, fragmentTls = false)
            .joinToString("") { String(it, Charsets.ISO_8859_1) }

    private fun clientHelloRecords(host: String, omitSni: Boolean, fragmentTls: Boolean): List<ByteArray> {
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 4000
            val received = CompletableFuture.supplyAsync {
                server.accept().use { socket ->
                    socket.soTimeout = 4000
                    val input = DataInputStream(socket.getInputStream())
                    val payloads = mutableListOf<ByteArray>()
                    var expectedHandshakeBytes = -1
                    var collectedHandshakeBytes = 0
                    while (expectedHandshakeBytes == -1 || collectedHandshakeBytes < expectedHandshakeBytes) {
                        assertEquals(22, input.readUnsignedByte())
                        input.readUnsignedShort()
                        val bytes = ByteArray(input.readUnsignedShort())
                        input.readFully(bytes)
                        if (expectedHandshakeBytes == -1 && bytes.size >= 4) {
                            val hsLen = ((bytes[1].toInt() and 0xFF) shl 16) or
                                ((bytes[2].toInt() and 0xFF) shl 8) or
                                (bytes[3].toInt() and 0xFF)
                            expectedHandshakeBytes = 4 + hsLen
                        }
                        collectedHandshakeBytes += bytes.size
                        payloads += bytes
                    }
                    payloads
                }
            }
            val config = PixivNetwork(
                dns = PixivNetwork.staticDns("$host 127.0.0.1"),
                proxy = Proxy.NO_PROXY,
                omitSni = omitSni,
                fragmentTls = fragmentTls,
            )
            val client = config.configure(OkHttpClient.Builder()).callTimeout(4, TimeUnit.SECONDS).build()
            val request = Request.Builder().url("https://$host:${server.localPort}/").build()
            try {
                client.newCall(request).execute().close()
                fail("unsigned server accepted")
            } catch (_: IOException) {
                return received.get(5, TimeUnit.SECONDS)
            }
            error("unexpected response")
        }
    }
}
