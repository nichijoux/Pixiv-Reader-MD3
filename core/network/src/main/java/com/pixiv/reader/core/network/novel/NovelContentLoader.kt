package com.pixiv.reader.core.network.novel

import android.content.Context
import android.util.Log
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.network.BuildConfig
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LoadedNovel(val novel: Novel?, val document: NovelDocument, val current: () -> Boolean)

@Singleton
class NovelContentLoader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
) {

    suspend fun load(novelId: Long): Result<LoadedNovel> = runCatching {
        val client = pixivRepository.pixivApi
        val generation = client.session.snapshot().generation
        val cookie = client.session.cookie()
        fun requireCurrent() {
            check(pixivRepository.pixivApi === client && client.session.snapshot().generation == generation &&
                client.session.cookie() == cookie)
        }
        val detail = client.api.getNovel(novelId).novel
        val html = withContext(Dispatchers.IO) {
            requireCurrent()
            val raw = client.api.getNovelHtml(novelId).use { it.string() }
            if (BuildConfig.DEBUG) logNovelHtml(novelId, raw)
            raw
        }
        requireCurrent()
        val webNovel = optionalNovelImage { client.webApi.getNovelWeb(novelId).body }
        val document = withContext(Dispatchers.IO) {
            requireCurrent()
            resolvePixivImages(
                parseOnlineNovel(html, webNovel?.textEmbeddedImages),
                web = { id ->
                    requireCurrent()
                    optionalNovelImage { client.webApi.getWebIllust(id).body }
                },
                detail = { id ->
                    requireCurrent()
                    optionalNovelImage { client.api.getIllust(id).illust }
                },
            )
        }
        requireCurrent()
        val imgCount = document.blocks.count { it is NovelBlock.Image }
        val unresolved = document.blocks
            .filterIsInstance<NovelBlock.Image>()
            .count { it.url.startsWith("pixivimage:") || it.url.startsWith("uploadedimage:") }
        Log.i(TAG, "novel[$novelId] 解析块=${document.blocks.size} 图片块=$imgCount 未解析协议串=$unresolved")
        if (BuildConfig.DEBUG) logParseResult(novelId, document)
        // 纯文本不依赖网页会话。插图映射可能依赖 Cookie，失效后必须重新解析。
        val webCookie = cookie.takeIf { imgCount > 0 }
        LoadedNovel(detail, document) {
            pixivRepository.pixivApi === client && client.session.snapshot().generation == generation &&
                (webCookie == null || client.session.cookie() == webCookie)
        }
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
