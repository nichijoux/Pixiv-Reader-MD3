package com.pixiv.reader.core.download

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

// 宿主保留输出流和打开选项。首块确认续写位置，末块关闭后再比较实际文件大小。
class TransferFile(
    private val offset: Long,
    private val limit: Long,
    private val size: () -> Long,
    private val open: (append: Boolean) -> OutputStream,
) : Closeable {
    private var stream: OutputStream? = null
    private var expected = -1L
    private var append = false
    private var written = 0L

    fun write(buffer: ByteArray, count: Int, total: Long, partial: Boolean): Long {
        require(count in 0..buffer.size)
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
        val output = stream ?: open(partial).also { stream = it }
        output.write(buffer, 0, count)
        written += count
        return written
    }

    override fun close() {
        stream?.close()
    }

    fun verify() {
        if (stream == null || !completeFile(size(), written) || expected >= 0 && written != expected) {
            throw EOFException("Incomplete download: $written / $expected")
        }
    }
}
