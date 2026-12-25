package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.media.FrameEntries
import com.pixiv.reader.core.common.media.FrameManifest
import com.pixiv.reader.shared.AnimationInfo
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.zip.ZipInputStream

/** 只读取元数据声明的帧，不将 ZIP 条目名当作文件路径。对展开后的总量和单帧分别设限。 */
class AnimationArchive private constructor(
    private val encoded: Map<String, ByteArray>,
    private val manifest: FrameManifest,
) {
    val count get() = manifest.frames.size
    fun bytes(index: Int) = encoded.getValue(manifest.frames[index].file)
    fun duration(index: Int) = manifest.frames[index].durationMillis

    companion object {
        internal fun validate(file: Path, info: AnimationInfo, active: () -> Unit) {
            val entries = FrameEntries(FrameManifest(info.frames), Files.size(file), active)
            ZipFile(file.toFile()).use { zip ->
                val all = zip.entries()
                while (all.hasMoreElements()) {
                    val entry = all.nextElement()
                    entries.visit(entry) { zip.getInputStream(entry).use { entries.copy(entry, it, null) } }
                }
            }
            entries.finish()
        }

        // ZipInputStream 读完最后一个文件就会结束，中央目录被截断时也可能没有报错。
        private fun hasDirectoryEnd(zip: ByteArray): Boolean {
            val tail = zip.size - 22
            for (i in tail downTo maxOf(0, tail - 65535)) {
                if (zip[i] != 0x50.toByte() || zip[i + 1] != 0x4b.toByte() ||
                    zip[i + 2] != 5.toByte() || zip[i + 3] != 6.toByte()) continue
                val commentLength = (zip[i + 20].toInt() and 255) or ((zip[i + 21].toInt() and 255) shl 8)
                if (i + commentLength == tail) return true
            }
            return false
        }

        suspend fun decode(zip: ByteArray, metadata: AnimationInfo): AnimationArchive {
            val manifest = FrameManifest(metadata.frames)
            val context = currentCoroutineContext()
            val archive = FrameEntries(manifest, zip.size.toLong()) { context.ensureActive() }
            require(hasDirectoryEnd(zip))
            val entries = mutableMapOf<String, ByteArray>()
            ZipInputStream(zip.inputStream()).use { input ->
                while (true) {
                    context.ensureActive()
                    val entry = input.nextEntry ?: break
                    archive.visit(entry) {
                        val out = ByteArrayOutputStream()
                        val size = archive.copy(entry, input, out)
                        entries[entry.name] = out.toByteArray()
                        size
                    }
                }
            }
            archive.finish()
            return AnimationArchive(entries, manifest)
        }
    }
}
