package com.pixiv.reader.core.network.novel

import com.pixiv.reader.core.network.session.PixivWebSession
import com.pixiv.reader.core.novel.util.ChapterCache
import kotlinx.coroutines.currentCoroutineContext
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.shared.Book
import java.io.IOException
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ResponseBody

data class LoadedNovel(val novel: Novel?, val document: NovelDocument, val current: () -> Boolean) {
    val book by lazy {
        Book(
            novel?.title.orEmpty(), novel?.user?.name.orEmpty(), document, novel?.series?.id,
            novel?.image_urls?.medium ?: novel?.image_urls?.square_medium, novel?.work(),
        )
    }
}

// 预读保留原文。显示转换可能跨过站点会话变更，转换后的副本不回写章节缓存。
suspend fun ChapterCache<LoadedNovel>.readBook(
    id: Long,
    display: suspend (Book) -> Book = { it },
    fetch: suspend (Long) -> LoadedNovel?,
): Book? {
    require(id > 0)
    // 暂时缺图的章节仍可阅读，重开或导出时允许重新补图。
    val chapter = load(id, { it.current() }, cacheable = { value ->
        value.document.blocks.none { block ->
            block is NovelBlock.Image && (block.url.startsWith("uploadedimage:") || block.url.startsWith("pixivimage:"))
        }
    }, read = fetch) ?: return null
    val book = display(chapter.book)
    currentCoroutineContext().ensureActive()
    check(chapter.current())
    return book
}

// 图片缺失不阻塞正文。只有用过站点接口的章节需要随网页 Cookie 一起失效。
internal suspend fun PixivWebSession.readOnlineNovel(
    id: Long,
    forExport: Boolean = false,
    readHtml: (ResponseBody) -> String,
): LoadedNovel = withContext(Dispatchers.IO) {
    val siteCurrent = guard()
    require(id > 0)
    fun checkConnection() {
        ensureActive()
        check(connected())
    }
    checkConnection()
    val body = async {
        ensureActive()
        check(connected())
        app.getNovelHtml(id).use(readHtml)
    }
    val detail = app.getNovel(id).novel
    checkConnection()
    val html = body.await()
    checkConnection()
    if (html.isBlank()) throw IOException("Empty novel response")
    val uploaded = html.contains("[uploadedimage:")
    val parsed = if (uploaded) null else parseOnlineNovel(html, null)
    val needsWeb = parsed == null || parsed.blocks.any { it is NovelBlock.Image && it.url.startsWith("pixivimage:") }
    val document = if (!needsWeb) requireNotNull(parsed) else request {
        val web = this
        // 整章共用一个补图预算，已成功的图片保留。导出沿用原有的完整请求超时。
        val started = TimeSource.Monotonic.markNow()
        suspend fun <T> lookup(block: suspend () -> T): T? {
            checkConnection()
            check(siteCurrent())
            if (forExport) return optionalNovelImage(block)
            return withTimeoutOrNull(2.seconds - started.elapsedNow()) { optionalNovelImage(block) }
        }
        val content = parsed ?: run {
            val images = lookup { web.getNovelWeb(id).body }
            parseOnlineNovel(html, images?.textEmbeddedImages)
        }
        resolvePixivImages(
            content,
            web = { lookup { web.getWebIllust(it).body } },
            detail = { lookup { app.getIllust(it).illust } },
        )
    }
    checkConnection()
    if (document.blocks.isEmpty()) throw IOException("Empty novel document")
    LoadedNovel(detail, document) { connected() && (!needsWeb || siteCurrent()) }.also { check(it.current()) }
}
