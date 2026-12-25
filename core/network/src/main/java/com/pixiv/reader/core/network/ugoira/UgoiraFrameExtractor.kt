package com.pixiv.reader.core.network.ugoira

import com.pixiv.api.model.GifFrame
import com.pixiv.reader.core.common.media.FrameEntries
import com.pixiv.reader.core.common.media.FrameManifest
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32
import java.util.zip.ZipEntry

/** 仅向私有帧目录发布完成校验的文件，保留旧版同名帧缓存。 */
object UgoiraFrameExtractor {

    fun unzip(
        zip: File,
        destDir: File,
        frames: List<GifFrame>,
        active: () -> Unit = {},
    ): List<UgoiraFrame> {
        active()
        val manifest = FrameManifest(frames.animationFrames())
        val archive = FrameEntries(manifest, zip.length(), active)
        java.util.zip.ZipFile(zip).use { source ->
            val entries = source.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                archive.visit(entry) {
                    val out = File(destDir, entry.name.substringAfterLast('/'))
                    if (matchesEntry(out, entry, active)) {
                        // 缓存帧匹配的只是目录中的 CRC，原始 ZIP 仍可能损坏，发布前也要读完条目。
                        return@visit source.getInputStream(entry).use { archive.copy(entry, it, null) }
                    }
                    val temporary = File.createTempFile("frame-", ".part", destDir)
                    try {
                        source.getInputStream(entry).use { input ->
                            temporary.outputStream().use { output -> archive.copy(entry, input, output) }
                        }
                        active()
                        try {
                            Files.move(temporary.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                        } catch (_: AtomicMoveNotSupportedException) {
                            Files.move(temporary.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        }
                        out.length()
                    } finally {
                        temporary.delete()
                    }
                }
            }
        }
        archive.finish()
        return manifest.frames.map {
            UgoiraFrame(File(destDir, it.file.substringAfterLast('/')), it.durationMillis)
        }
    }

    private fun matchesEntry(file: File, entry: ZipEntry, active: () -> Unit): Boolean {
        if (Files.isSymbolicLink(file.toPath()) || !file.isFile || file.length() != entry.size) return false
        val crc = CRC32()
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                active()
                val count = input.read(buffer)
                if (count < 0) break
                crc.update(buffer, 0, count)
            }
        }
        return crc.value == entry.crc
    }
}
