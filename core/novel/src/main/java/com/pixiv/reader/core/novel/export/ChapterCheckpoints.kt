package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.*
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// 清单顺序来自已校验的选章。旧 Android 断点包含作者和标题，桌面用目录补齐这些字段。
class ChapterCheckpoints<T>(
    private val file: (index: Int, id: Long) -> File,
    private val decode: (index: Int, content: String) -> Pair<T, NovelDocument>?,
    private val encode: (T, NovelDocument) -> String,
    private val identify: (T) -> Long,
    private val maxBytes: Long = Long.MAX_VALUE,
    private val required: Boolean = true,
) {
    suspend fun read(
        ids: List<Long>,
        checkOwner: () -> Unit = {},
        progress: suspend (done: Int, count: Int) -> Unit = { _, _ -> },
        fetch: suspend (index: Int, id: Long) -> Pair<T, NovelDocument>,
    ): List<Pair<T, NovelDocument>> {
        require(ids.isNotEmpty())
        val context = currentCoroutineContext()
        fun active() {
            context.ensureActive()
            checkOwner()
        }
        var remaining = maxBytes
        return ids.mapIndexed { index, id ->
            active()
            require(id > 0)
            val target = file(index, id).toPath()
            fun valid(chapter: Pair<T, NovelDocument>) =
                identify(chapter.first) == id && chapter.second.isCompleteChapter()

            val cached = if (Files.isRegularFile(target, NOFOLLOW_LINKS) && Files.size(target) in 1..remaining) {
                try {
                    val content = Files.newInputStream(target, NOFOLLOW_LINKS).use {
                        it.readBytes().decodeToString(throwOnInvalidSequence = true)
                    }
                    decode(index, content)?.takeIf(::valid)
                } catch (e: IOException) {
                    if (required && e !is java.nio.charset.CharacterCodingException) throw e
                    null
                }
            } else null
            val chapter = cached ?: fetch(index, id).also { loaded ->
                active()
                require(valid(loaded))
                val bytes = encode(loaded.first, loaded.second).encodeToByteArray()
                require(bytes.size <= remaining)
                active()
                try {
                    Files.write(target, bytes, CREATE, TRUNCATE_EXISTING, WRITE, NOFOLLOW_LINKS)
                } catch (e: IOException) {
                    // Android 的私有断点是可选优化。桌面仍须执行整本的磁盘预算。
                    if (required) throw e
                }
            }
            if (maxBytes != Long.MAX_VALUE) remaining -= Files.size(target)
            active()
            progress(index + 1, ids.size)
            chapter
        }
    }
}
