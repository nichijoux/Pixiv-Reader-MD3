package com.pixiv.api.network

import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import java.nio.channels.SocketChannel
import javax.net.SocketFactory

/**
 * 包装原生 [Socket] 并在发送首个 TLS ClientHello 时对 SNI 所在位置执行 TLS Record 分片。
 *
 * 外层子类不绑定自身 FileDescriptor，使 Android Conscrypt 自动回退到 ConscryptEngineSocket，
 * 确保 ClientHello 必然流经 Java 层 [OutputStream] 而非被 BoringSSL 通过原生 fd 绕过。
 */
internal class TlsFragmentingSocketFactory(
    private val shouldSplitHost: (String) -> Boolean,
    private val delayMs: Long = DEFAULT_FRAGMENT_DELAY_MS,
) : SocketFactory() {
    override fun createSocket(): Socket = FragmentingSocket(shouldSplitHost, delayMs)

    override fun createSocket(host: String, port: Int): Socket =
        FragmentingSocket(shouldSplitHost, delayMs).apply {
            connect(InetSocketAddress(host, port))
        }

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
        FragmentingSocket(shouldSplitHost, delayMs).apply {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port))
        }

    override fun createSocket(host: InetAddress, port: Int): Socket =
        FragmentingSocket(shouldSplitHost, delayMs).apply {
            connect(InetSocketAddress(host, port))
        }

    override fun createSocket(
        address: InetAddress,
        port: Int,
        localAddress: InetAddress,
        localPort: Int,
    ): Socket = FragmentingSocket(shouldSplitHost, delayMs).apply {
        bind(InetSocketAddress(localAddress, localPort))
        connect(InetSocketAddress(address, port))
    }

    companion object {
        const val DEFAULT_FRAGMENT_DELAY_MS = 10L
    }
}

internal class FragmentingSocket(
    private val shouldSplitHost: (String) -> Boolean,
    private val delayMs: Long = TlsFragmentingSocketFactory.DEFAULT_FRAGMENT_DELAY_MS,
) : Socket() {
    private val raw = Socket()
    private var wrappedOutput: OutputStream? = null

    override fun connect(endpoint: SocketAddress) {
        raw.connect(endpoint)
        runCatching { raw.tcpNoDelay = true }
    }

    override fun connect(endpoint: SocketAddress, timeout: Int) {
        raw.connect(endpoint, timeout)
        runCatching { raw.tcpNoDelay = true }
    }

    override fun bind(bindpoint: SocketAddress?) = raw.bind(bindpoint)
    override fun getInetAddress(): InetAddress? = raw.inetAddress
    override fun getLocalAddress(): InetAddress = raw.localAddress
    override fun getPort(): Int = raw.port
    override fun getLocalPort(): Int = raw.localPort
    override fun getRemoteSocketAddress(): SocketAddress? = raw.remoteSocketAddress
    override fun getLocalSocketAddress(): SocketAddress? = raw.localSocketAddress
    override fun getChannel(): SocketChannel? = null
    override fun getInputStream(): InputStream = raw.getInputStream()

    @Synchronized
    override fun getOutputStream(): OutputStream {
        return wrappedOutput ?: TlsFragmentingOutputStream(
            delegate = raw.getOutputStream(),
            shouldSplitHost = shouldSplitHost,
            delayMs = delayMs,
        ).also { wrappedOutput = it }
    }

    override fun setTcpNoDelay(on: Boolean) { raw.tcpNoDelay = on }
    override fun getTcpNoDelay(): Boolean = raw.tcpNoDelay
    override fun setSoLinger(on: Boolean, linger: Int) = raw.setSoLinger(on, linger)
    override fun getSoLinger(): Int = raw.soLinger
    override fun sendUrgentData(data: Int) = raw.sendUrgentData(data)
    override fun setOOBInline(on: Boolean) { raw.oobInline = on }
    override fun getOOBInline(): Boolean = raw.oobInline
    override fun setSoTimeout(timeout: Int) { raw.soTimeout = timeout }
    override fun getSoTimeout(): Int = raw.soTimeout
    override fun setSendBufferSize(size: Int) { raw.sendBufferSize = size }
    override fun getSendBufferSize(): Int = raw.sendBufferSize
    override fun setReceiveBufferSize(size: Int) { raw.receiveBufferSize = size }
    override fun getReceiveBufferSize(): Int = raw.receiveBufferSize
    override fun setKeepAlive(on: Boolean) { raw.keepAlive = on }
    override fun getKeepAlive(): Boolean = raw.keepAlive
    override fun setTrafficClass(tc: Int) { raw.trafficClass = tc }
    override fun getTrafficClass(): Int = raw.trafficClass
    override fun setReuseAddress(on: Boolean) { raw.reuseAddress = on }
    override fun getReuseAddress(): Boolean = raw.reuseAddress
    override fun close() = raw.close()
    override fun shutdownInput() = raw.shutdownInput()
    override fun shutdownOutput() = raw.shutdownOutput()
    override fun isConnected(): Boolean = raw.isConnected
    override fun isBound(): Boolean = raw.isBound
    override fun isClosed(): Boolean = raw.isClosed
    override fun isInputShutdown(): Boolean = raw.isInputShutdown
    override fun isOutputShutdown(): Boolean = raw.isOutputShutdown
    override fun setPerformancePreferences(connectionTime: Int, latency: Int, bandwidth: Int) =
        raw.setPerformancePreferences(connectionTime, latency, bandwidth)
}

internal class TlsFragmentingOutputStream(
    private val delegate: OutputStream,
    private val shouldSplitHost: (String) -> Boolean,
    private val delayMs: Long = TlsFragmentingSocketFactory.DEFAULT_FRAGMENT_DELAY_MS,
) : OutputStream() {
    private var firstWrite = true

    override fun write(b: Int) {
        firstWrite = false
        delegate.write(b)
    }

    override fun write(b: ByteArray, off: Int, len: Int) {
        if (firstWrite) {
            firstWrite = false
            val records = splitClientHelloRecord(b, off, len, shouldSplitHost)
            if (records.isNotEmpty()) {
                records.forEachIndexed { index, record ->
                    delegate.write(record)
                    delegate.flush()
                    if (delayMs > 0L && index + 1 < records.size) {
                        try {
                            Thread.sleep(delayMs)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                        }
                    }
                }
                return
            }
        }
        delegate.write(b, off, len)
    }

    override fun flush() = delegate.flush()
    override fun close() = delegate.close()
}

/**
 * 若写入块是一条完整的 TLS Handshake ClientHello 记录且其 SNI 命中 [shouldSplitHost]，
 * 按 RFC 5246/8446 将该记录在 SNI 域名处拆分为多条独立 TLSPlaintext 记录；否则返回空列表表示原样透传。
 */
internal fun splitClientHelloRecord(
    buffer: ByteArray,
    offset: Int,
    length: Int,
    shouldSplitHost: (String) -> Boolean,
): List<ByteArray> {
    if (length < 6 || offset < 0 || offset + length > buffer.size) return emptyList()
    if (buffer[offset] != 0x16.toByte() || buffer[offset + 1] != 0x03.toByte()) return emptyList()
    val recordLen = readU16(buffer, offset + 3)
    if (5 + recordLen != length) return emptyList()
    val payloadOffset = offset + 5
    if (buffer[payloadOffset] != 0x01.toByte()) return emptyList()

    val sniSpan = findClientHelloSniSpan(buffer, payloadOffset, recordLen) ?: return emptyList()
    val host = String(buffer, payloadOffset + sniSpan.first, sniSpan.last - sniSpan.first + 1, Charsets.US_ASCII)
    if (!shouldSplitHost(host)) return emptyList()

    val cuts = mutableListOf(0)
    var pos = sniSpan.first + 2
    while (pos <= sniSpan.last) {
        cuts += pos
        pos += 4
    }
    if (cuts.last() != recordLen) cuts += recordLen

    val verMajor = buffer[offset + 1]
    val verMinor = buffer[offset + 2]
    val records = ArrayList<ByteArray>(cuts.size - 1)
    for (i in 0 until cuts.lastIndex) {
        val start = cuts[i]
        val end = cuts[i + 1]
        val partLen = end - start
        if (partLen <= 0) continue
        val record = ByteArray(5 + partLen)
        record[0] = 0x16.toByte()
        record[1] = verMajor
        record[2] = verMinor
        record[3] = ((partLen ushr 8) and 0xFF).toByte()
        record[4] = (partLen and 0xFF).toByte()
        System.arraycopy(buffer, payloadOffset + start, record, 5, partLen)
        records += record
    }
    return records
}

private fun findClientHelloSniSpan(buffer: ByteArray, base: Int, payloadLen: Int): IntRange? {
    // HandshakeType(1) + Length(3) + ClientVersion(2) + Random(32) = 38 字节
    var pos = 38
    if (pos + 1 > payloadLen) return null
    val sessionIdLen = buffer[base + pos].toInt() and 0xFF
    pos += 1 + sessionIdLen
    if (pos + 2 > payloadLen) return null
    val cipherSuitesLen = readU16(buffer, base + pos)
    pos += 2 + cipherSuitesLen
    if (pos + 1 > payloadLen) return null
    val compMethodsLen = buffer[base + pos].toInt() and 0xFF
    pos += 1 + compMethodsLen
    if (pos + 2 > payloadLen) return null
    val extensionsLen = readU16(buffer, base + pos)
    pos += 2
    val extensionsEnd = (pos + extensionsLen).coerceAtMost(payloadLen)

    while (pos + 4 <= extensionsEnd) {
        val extType = readU16(buffer, base + pos)
        val extLen = readU16(buffer, base + pos + 2)
        pos += 4
        if (pos + extLen > extensionsEnd) return null
        if (extType == 0x0000 && extLen >= 5) {
            var sniPos = pos + 2
            val sniEnd = (sniPos + readU16(buffer, base + pos)).coerceAtMost(pos + extLen)
            while (sniPos + 3 <= sniEnd) {
                val nameType = buffer[base + sniPos].toInt() and 0xFF
                val nameLen = readU16(buffer, base + sniPos + 1)
                sniPos += 3
                if (sniPos + nameLen > sniEnd) return null
                if (nameType == 0x00 && nameLen > 0) {
                    return sniPos until (sniPos + nameLen)
                }
                sniPos += nameLen
            }
        }
        pos += extLen
    }
    return null
}

private fun readU16(buffer: ByteArray, index: Int): Int =
    ((buffer[index].toInt() and 0xFF) shl 8) or (buffer[index + 1].toInt() and 0xFF)
