package com.pixiv.reader.core.network.ugoira

import com.pixiv.reader.core.common.media.AnimationFrame
import com.pixiv.reader.core.common.media.FrameEntries
import com.pixiv.reader.core.common.media.FrameManifest
import com.pixiv.reader.core.common.media.readArchive
import java.io.File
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
        frames: List<AnimationFrame>,
        active: () -> Unit = {},
    ): List<UgoiraFrame> {
        active()
        val manifest = FrameManifest(frames)
        val archive = FrameEntries(manifest, zip.length(), active)
        archive.readArchive(zip) { entry, input ->
            val out = File(destDir, entry.name.substringAfterLast('/'))
            // 已缓存的帧不能代替对本次压缩包的校验。
            if (matchesEntry(out, entry, active)) return@readArchive archive.copy(entry, input, null)
            out.publishCache("frame-", active) { output -> archive.copy(entry, input, output) }
            out.length()
        }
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

internal inline fun File.publishCache(prefix: String, active: () -> Unit, write: (java.io.OutputStream) -> Unit) {
    val temporary = File.createTempFile(prefix, ".part", parentFile)
    try {
        temporary.outputStream().use(write)
        active()
        try {
            Files.move(temporary.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(temporary.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    } finally {
        temporary.delete()
    }
}
