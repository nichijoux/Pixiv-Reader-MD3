package com.pixiv.reader.desktop.download

import com.pixiv.reader.shared.AnimationInfo
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.util.zip.ZipInputStream

/** 只读取元数据声明的帧，不将 ZIP 条目名当作文件路径。对展开后的总量和单帧分别设限。 */
class AnimationArchive private constructor(
    private val encoded: Map<String, ByteArray>,
    private val metadata: AnimationInfo,
) {
    val count get() = metadata.frames.size
    fun bytes(index: Int) = encoded.getValue(metadata.frames[index].file)
    fun duration(index: Int) = metadata.frames[index].durationMillis

    companion object {
        suspend fun decode(zip: ByteArray, metadata: AnimationInfo): AnimationArchive {
            require(metadata.frames.size in 1..5000)
            val expected = metadata.frames.mapTo(mutableSetOf()) { it.file }
            val entries = mutableMapOf<String, ByteArray>()
            var budget = 192 * 1024 * 1024
            val context = currentCoroutineContext()
            ZipInputStream(zip.inputStream()).use { input ->
                while (entries.size < expected.size) {
                    context.ensureActive()
                    val entry = input.nextEntry ?: break
                    require(!entry.isDirectory && entry.name in expected && entry.name !in entries)
                    val limit = minOf(budget, 24 * 1024 * 1024)
                    val frame = input.readNBytes(limit + 1)
                    require(frame.size in 1..limit)
                    budget -= frame.size
                    entries[entry.name] = frame
                }
            }
            require(entries.size == expected.size)
            return AnimationArchive(entries, metadata)
        }
    }
}
