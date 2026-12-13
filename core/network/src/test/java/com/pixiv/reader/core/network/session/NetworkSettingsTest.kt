package com.pixiv.reader.core.network.session

import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.Proxy
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class NetworkSettingsTest {
    @Test
    fun defaultsUseSystemProxyAndNoImageMirror() {
        val defaults = NetworkSettings().build()
        assertNull(defaults.proxy)
        assertEquals("", defaults.imageHost)
    }

    @Test
    fun explicitProxyConfiguresClientAndValidatesPort() {
        for (type in listOf(Proxy.Type.HTTP, Proxy.Type.SOCKS)) {
            val settings = NetworkSettings(
                proxyMode = type.name.lowercase(),
                proxyHost = "proxy.example",
                proxyPort = "8080",
            )
            val client = settings.build().configure(OkHttpClient.Builder()).build()
            assertEquals(type, client.proxy?.type())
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
