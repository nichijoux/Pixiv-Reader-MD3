package com.pixiv.reader.core.network.novel

import android.content.Context
import android.util.Log
import com.pixiv.reader.core.network.BuildConfig
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.novel.model.NovelDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

@Singleton
class NovelContentLoader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
) {

    suspend fun load(novelId: Long): Result<LoadedNovel> = runCatching {
        val client = pixivRepository.pixivApi
        val generation = client.session.snapshot().generation
        val webCurrent = pixivRepository.webSessionGuard()
        client.api.readOnlineNovel(
            novelId,
            current = { pixivRepository.pixivApi === client && client.session.snapshot().generation == generation },
            siteCurrent = webCurrent,
            readHtml = { body -> body.string().also { if (BuildConfig.DEBUG) logNovelHtml(novelId, it) } },
            withSite = { block -> block(client.webApi) },
        ).also { if (BuildConfig.DEBUG) logParseResult(novelId, it.document) }
    }.onFailure { if (it is CancellationException) throw it }

    /** 调试：HTML 落盘 cacheDir/novel_debug/{id}.html，便于排查「没有正文内容」。 */
    private fun logNovelHtml(novelId: Long, html: String) {
        runCatching {
            Log.d(TAG, "novel[$novelId] html length=${html.length}")
            // 分段打印前 1200 字符（避免 logcat 单行截断）
            val preview = html.take(1200)
            Log.d(TAG, "novel[$novelId] html head:\n$preview")
            val dir = File(context.cacheDir, "novel_debug").apply { mkdirs() }
            val file = File(dir, "${novelId}.html")
            file.writeText(html)
            Log.d(TAG, "novel[$novelId] html saved to: ${file.absolutePath}")
        }.onFailure { Log.w(TAG, "logNovelHtml failed", it) }
    }

    private fun logParseResult(novelId: Long, document: NovelDocument) {
        runCatching {
            Log.d(TAG, "parse result: blocks=${document.blocks.size}, textLength=${document.textLength}")
            if (document.blocks.isEmpty()) {
                Log.d(TAG, "parse produced NO blocks (fullText empty)")
            } else {
                val types = document.blocks.take(20).map { it::class.simpleName }
                Log.d(TAG, "first 20 block types: $types")
                Log.d(TAG, "fullText head: ${document.fullText.take(300)}")
            }
        }.onFailure { Log.w(TAG, "logParseResult failed", it) }
    }

    private companion object {
        const val TAG = "NovelContentLoader"
    }
}
