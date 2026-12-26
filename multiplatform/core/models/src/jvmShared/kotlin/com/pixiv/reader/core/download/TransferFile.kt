package com.pixiv.reader.core.download

import java.nio.file.StandardOpenOption
import com.pixiv.reader.core.common.download.completeFile
import java.io.Closeable
import java.io.EOFException
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

// 目标已登记但暂存文件仍在时，同名成品可能属于用户。
fun publishedFile(file: Path, part: Path? = null): Boolean =
    Files.isRegularFile(file, NOFOLLOW_LINKS) && completeFile(Files.size(file)) &&
        (part == null || Files.notExists(part, NOFOLLOW_LINKS))

// 同一暂存文件从测量断点到关闭和复核都在认领期内。HTTP 重发前不会截断旧文件。
suspend fun transferTo(
    file: Path,
    limit: Long,
    active: () -> Unit,
    open: (Boolean) -> OutputStream = { append ->
        Files.newOutputStream(
            file, StandardOpenOption.CREATE, StandardOpenOption.WRITE, NOFOLLOW_LINKS,
            if (append) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING,
        ).buffered()
    },
    receive: suspend (TransferFile) -> Unit,
) {
    active()
    require(limit > 0 && !Files.isSymbolicLink(file))
    val offset = if (Files.isRegularFile(file, NOFOLLOW_LINKS)) Files.size(file) else 0L
    val target = TransferFile(offset, limit, file, open)
    target.use { receive(it) }
    active()
    target.verify()
}

class TransferFile internal constructor(
    val offset: Long,
    private val limit: Long,
    private val file: Path,
    private val open: (append: Boolean) -> OutputStream,
) : Closeable {
    private var stream: OutputStream? = null
    private var expected = -1L
    private var append = false
    private var reused = false
    private var written = 0L

    private fun size() = if (Files.isRegularFile(file, NOFOLLOW_LINKS)) Files.size(file) else 0L

    fun write(buffer: ByteArray, count: Int, total: Long, partial: Boolean): Long {
        require(count in 0..buffer.size)
        check(!reused)
        if (stream == null) {
            if (partial && offset > 0 && size() != offset) throw EOFException("Checkpoint changed")
            written = if (partial) offset else 0L
            expected = total
            append = partial
        } else {
            check(total == expected && partial == append)
        }
        // 416 只允许回传一个空块作为完整前缀的确认。
        check(count > 0 || (stream == null && partial && offset > 0 && offset == total))
        if (total > limit || count > limit - written || (total >= 0 && count > total - written)) {
            throw EOFException("Excess download bytes")
        }
        if (count == 0) {
            reused = true
            return written
        }
        val output = stream ?: open(partial).also { stream = it }
        output.write(buffer, 0, count)
        written += count
        return written
    }

    override fun close() {
        stream?.close()
    }

    fun verify() {
        if (!completeFile(size(), written) || expected >= 0 && written != expected) {
            throw EOFException("Incomplete download: $written / $expected")
        }
    }
}
