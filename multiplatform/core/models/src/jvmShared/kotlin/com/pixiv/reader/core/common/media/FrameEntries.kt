package com.pixiv.reader.core.common.media

import java.io.File
import java.util.zip.ZipFile
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry

// 共享条目检查与展开预算。宿主决定是复用已有文件、写入临时文件，还是保留编码字节。
class FrameEntries(manifest: FrameManifest, bytes: Long, private val active: () -> Unit) {
    private val missing = manifest.files.toMutableSet()
    private val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    private var remaining = ANIMATION_TOTAL_BYTES
    private val limit get() = minOf(remaining, ANIMATION_FRAME_BYTES)

    init {
        require(bytes in 1..ANIMATION_ARCHIVE_BYTES.toLong())
    }

    fun visit(entry: ZipEntry, read: () -> Long) {
        active()
        if (entry.isDirectory && entry.size == 0L) return
        if (entry.isDirectory || !missing.remove(entry.name)) throw IOException("Unexpected animation entry")
        if (entry.size == 0L || entry.size > limit) throw IOException("Invalid frame size")
        val length = read()
        if (length !in 1..limit.toLong() || length != entry.size) throw IOException("Incomplete animation frame")
        remaining -= length.toInt()
    }

    fun copy(entry: ZipEntry, source: InputStream, target: OutputStream?): Long {
        val crc = CRC32()
        var bytes = 0L
        while (true) {
            active()
            val count = source.read(buffer)
            active()
            if (count < 0) break
            if (count > limit - bytes) throw IOException("Animation frame too large")
            target?.write(buffer, 0, count)
            crc.update(buffer, 0, count)
            bytes += count
        }
        if (bytes == 0L || bytes != entry.size || crc.value != entry.crc) throw IOException("Damaged animation frame")
        return bytes
    }

    fun finish() {
        active()
        if (missing.isNotEmpty()) throw IOException("Missing animation frame")
    }
}

// 文件条目按 ZIP 实际顺序检查，播放和导出仍按元数据索引。宿主只控制文件复用和发布。
fun FrameEntries.readArchive(
    file: File,
    read: (ZipEntry, InputStream) -> Long = { entry, input -> copy(entry, input, null) },
) {
    ZipFile(file).use { source ->
        val entries = source.entries()
        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            visit(entry) { source.getInputStream(entry).use { input -> read(entry, input) } }
        }
    }
    finish()
}

// 按元数据下标拉取帧，允许相同文件重复出现。只有编码器读完全部帧且封口成功才允许发布。
class EncodingFrames<T : Any>(
    count: Int,
    duration: (Int) -> Int,
    private val dimensions: (Int) -> Pair<Int, Int>,
    private val decode: (Int) -> T?,
    private val active: () -> Unit,
) {
    init {
        require(count in 1..ANIMATION_FRAME_LIMIT)
        active()
    }

    val delays = IntArray(count, duration)
    val size = checkedSize(0)
    private var next = 0

    private fun checkedSize(index: Int): Pair<Int, Int> {
        val size = dimensions(index)
        val (width, height) = size
        require(width > 0 && height > 0 && width.toLong() * height <= ANIMATION_FRAME_PIXELS)
        return size
    }

    fun frame(index: Int): T {
        active()
        check(index == next && index in delays.indices)
        if (index != 0) checkedSize(index)
        val image = requireNotNull(decode(index))
        next++
        return image
    }

    fun finish(output: File) {
        active()
        check(next == delays.size && output.isFile && output.length() > 0L)
    }
}
