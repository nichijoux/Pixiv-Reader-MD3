package com.pixiv.reader.desktop

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.OverlappingFileLockException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermission
import java.security.SecureRandom
import java.util.Base64
import kotlin.concurrent.thread

/** 同一用户配置目录只允许一个写入者。转发前双向核对临时标识，不把回调链接写入文件或日志。 */
internal class DesktopInstance private constructor(
    private val lock: FileChannel,
    private val endpoint: Path,
    private val receive: (String) -> Unit,
) : AutoCloseable {
    private val server = ServerSocket(0, 4, InetAddress.getLoopbackAddress())
    private val token = randomToken()
    private val proof = randomToken()

    init {
        Files.writeString(endpoint, "${server.localPort} $token $proof")
        thread(isDaemon = true, name = "pixiv-reader-callback") {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 2000
                        val input = DataInputStream(socket.getInputStream())
                        val output = DataOutputStream(socket.getOutputStream())
                        if (input.readUTF() != token) return@use
                        output.writeUTF(proof)
                        val data = input.readUTF()
                        if (!valid(data)) return@use
                        receive(data)
                        output.writeBoolean(true)
                    }
                } catch (_: IOException) {
                    // 单次握手失败不影响下一次浏览器回调。
                }
            }
        }
    }

    override fun close() {
        try {
            server.close()
            Files.deleteIfExists(endpoint)
        } finally {
            lock.close()
        }
    }

    companion object {
        private fun randomToken() = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))

        private fun valid(value: String) = value.isEmpty() || value.length <= 8192 &&
            value.startsWith("pixiv://") && value.none { it.isISOControl() }

        fun open(root: Path, argument: String, receive: (String) -> Unit): DesktopInstance? {
            Files.createDirectories(root)
            if ("posix" in root.fileSystem.supportedFileAttributeViews()) {
                Files.setPosixFilePermissions(root, setOf(PosixFilePermission.OWNER_READ,
                    PosixFilePermission.OWNER_WRITE, PosixFilePermission.OWNER_EXECUTE))
            }
            val endpoint = root.resolve("instance")
            val lock = FileChannel.open(root.resolve("instance.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
            val acquired = try { lock.tryLock() != null } catch (_: OverlappingFileLockException) { false }
            val message = argument.takeIf(::valid).orEmpty()
            if (acquired) {
                return try {
                    DesktopInstance(lock, endpoint, receive).also { if (message.isNotEmpty()) receive(message) }
                } catch (e: Exception) {
                    lock.close()
                    throw e
                }
            }
            lock.close()
            repeat(20) {
                if (forward(endpoint, message)) return null
                Thread.sleep(100)
            }
            throw IOException("Application instance unavailable")
        }

        private fun forward(endpoint: Path, message: String) = runCatching {
            val (port, token, proof) = Files.readString(endpoint).split(' ')
            Socket().use { socket ->
                socket.soTimeout = 1500
                socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port.toInt()), 500)
                val output = DataOutputStream(socket.getOutputStream())
                val input = DataInputStream(socket.getInputStream())
                output.writeUTF(token)
                check(input.readUTF() == proof)
                output.writeUTF(message)
                input.readBoolean()
            }
        }.getOrDefault(false)
    }
}
