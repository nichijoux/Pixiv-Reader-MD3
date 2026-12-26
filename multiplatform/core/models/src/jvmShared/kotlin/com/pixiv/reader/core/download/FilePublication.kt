package com.pixiv.reader.core.download

import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

// 只替换宿主已确认归属的私有文件。用户的公开导出仍须独占创建，不能覆盖同名文件。
inline fun Path.replaceFrom(
    pending: Path,
    allowFallback: Boolean = false,
    write: (Path) -> Unit,
) {
    require(parent == pending.parent && pending != this && !Files.isSymbolicLink(pending))
    try {
        write(pending)
        try {
            Files.move(pending, this, ATOMIC_MOVE, REPLACE_EXISTING)
        } catch (error: AtomicMoveNotSupportedException) {
            if (!allowFallback) throw error
            Files.move(pending, this, REPLACE_EXISTING)
        }
    } finally {
        Files.deleteIfExists(pending)
    }
}

// 阻塞读取期间可能发生切号或取消，写出前再次检查。返回值仅包含已交给调用方的字节。
inline fun InputStream.readChunks(
    active: () -> Unit,
    buffer: ByteArray = ByteArray(DEFAULT_BUFFER_SIZE),
    consume: (bytes: ByteArray, count: Int, offset: Long) -> Unit,
): Long {
    var total = 0L
    while (true) {
        active()
        val count = read(buffer)
        active()
        if (count < 0) return total
        consume(buffer, count, total)
        total += count
    }
}
