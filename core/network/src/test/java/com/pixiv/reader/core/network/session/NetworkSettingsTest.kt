package com.pixiv.reader.core.network.session

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.Proxy
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class NetworkSettingsTest {
    @Test
    fun presetResolvesFourHostsWithoutReplacingCustomEntries() {
        val settings = NetworkSettings(
            proxyMode = "direct",
            dnsMode = "preset",
            staticHosts = "i.pximg.net 192.0.2.1",
        )
        val dns = settings.build().dns
        for (host in listOf("app-api.pixiv.net", "oauth.secure.pixiv.net")) {
            assertEquals("210.140.139.155", dns.lookup(host).single().hostAddress)
        }
        for (host in listOf("i.pximg.net", "s.pximg.net")) {
            assertEquals("210.140.139.133", dns.lookup(host).single().hostAddress)
        }
        val custom = settings.copy(dnsMode = "static").build()
        assertEquals("192.0.2.1", custom.dns.lookup("i.pximg.net").single().hostAddress)
        assertSame(Dns.SYSTEM, NetworkSettings().build().dns)
    }

    @Test
    fun directBypassEnablesFragmentTlsAndOmitsPximgSni() {
        val settings = NetworkSettings(proxyMode = "direct", dnsMode = "bypass")
        assertTrue(settings.isDirectBypass)
        assertFalse(settings.hasCustomAdvanced)
        val built = settings.build()
        assertSame(Proxy.NO_PROXY, built.proxy)
        assertTrue(built.fragmentTls)
        assertTrue(built.omitSni)
        assertEquals("210.140.139.133", built.dns.lookup("i.pximg.net").first().hostAddress)
    }

    @Test
    fun defaultsAndExplicitDirectAreDistinct() {
        val defaults = NetworkSettings().build()
        assertNull(defaults.proxy)
        assertSame(Dns.SYSTEM, defaults.dns)
        assertFalse(defaults.omitSni)
        val direct = NetworkSettings(proxyMode = "direct", dnsMode = "doh",
            dohUrl = "https://dns.example/dns-query").build()
        assertSame(Proxy.NO_PROXY, direct.proxy)
        assertNotSame(Dns.SYSTEM, direct.dns)
    }

    @Test
    fun proxyUsesRemoteResolutionAndValidatesPort() {
        for (type in listOf(Proxy.Type.HTTP, Proxy.Type.SOCKS)) {
            val settings = NetworkSettings(proxyMode = type.name.lowercase(), proxyHost = "proxy.example",
                proxyPort = "8080", dnsMode = "static")
            val client = settings.build().configure(OkHttpClient.Builder()).build()
            assertEquals(type, client.proxy?.type())
            assertSame(Dns.SYSTEM, client.dns)
            assertTrue(runCatching { settings.copy(proxyPort = "65536").build() }.isFailure)
        }
    }

    @Test
    fun probeFailureClassificationDistinguishesCommonNetworkErrors() {
        assertEquals(NetworkProbeError.DNS_FAILED, classifyProbeFailure(UnknownHostException("nxdomain")))
        assertEquals(NetworkProbeError.TIMEOUT, classifyProbeFailure(SocketTimeoutException("read timed out")))
        assertEquals(NetworkProbeError.TIMEOUT, classifyProbeFailure(InterruptedIOException("timeout")))
        assertEquals(NetworkProbeError.CONNECTION_REFUSED, classifyProbeFailure(ConnectException("ECONNREFUSED")))
        assertEquals(
            NetworkProbeError.CONNECTION_RESET,
            classifyProbeFailure(SSLHandshakeException("Connection closed by peer")),
        )
        assertEquals(
            NetworkProbeError.TLS_FAILED,
            classifyProbeFailure(SSLHandshakeException("Chain validation failed")),
        )
        assertEquals(
            NetworkProbeError.CONNECTION_RESET,
            classifyProbeFailure(SocketException("Connection reset")),
        )
        assertEquals(NetworkProbeError.NETWORK_ERROR, classifyProbeFailure(IOException("other")))
    }
}
