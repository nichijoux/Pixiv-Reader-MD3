package com.pixiv.reader.core.network.ugoira

import com.pixiv.api.model.GifFrame
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry

/**
 * ugoira 帧 zip 解压（导出器与在线加载器共用）：按 ZIP 长度和 CRC 校验断点帧，完整写入后发布。
 * 本对象统一抛异常，错误策略由调用方决定（导出器删 zip 后重抛 → failed；加载器删 zip 后返回 null）。
 */
internal object UgoiraFrameExtractor {

    /** 帧延时下限 10ms；`frame.file` 为 null 的帧跳过。 */
    fun unzip(zip: File, destDir: File, frames: List<GifFrame>): List<UgoiraFrame> =
        java.util.zip.ZipFile(zip).use { zf ->
            frames.mapNotNull { frame ->
                val entryName = frame.file ?: return@mapNotNull null
                val out = File(destDir, entryName.substringAfterLast('/'))
                val entry = zf.getEntry(entryName)
                    ?: throw IOException("missing zip entry: $entryName")
                if (entry.isDirectory || entry.size <= 0L) throw IOException("empty zip frame: $entryName")
                if (!matchesEntry(out, entry)) {
                    val temporary = File.createTempFile("frame-", ".part", destDir)
                    try {
                        zf.getInputStream(entry).use { input ->
                            temporary.outputStream().use { output -> input.copyTo(output) }
                        }
                        if (!matchesEntry(temporary, entry)) throw IOException("incomplete zip frame: $entryName")
                        try {
                            Files.move(temporary.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                        } catch (_: AtomicMoveNotSupportedException) {
                            Files.move(temporary.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                    } finally {
                        temporary.delete()
                    }
                }
                UgoiraFrame(file = out, delayMs = (frame.delay ?: 80).coerceAtLeast(10))
            }
        }

    private fun matchesEntry(file: File, entry: ZipEntry): Boolean {
        if (!file.isFile || file.length() != entry.size) return false
        val crc = CRC32()
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                crc.update(buffer, 0, count)
            }
        }
        return crc.value == entry.crc
    }
}
