package com.pixiv.reader.core.network.session

import java.net.Proxy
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
}
