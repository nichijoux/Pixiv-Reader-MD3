package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Novel
import com.pixiv.api.network.AppApi
import com.pixiv.api.network.PixivWebApi
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.shared.Book
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody

data class LoadedNovel(val novel: Novel?, val document: NovelDocument, val current: () -> Boolean)

fun Novel?.book(document: NovelDocument) = Book(
    this?.title.orEmpty(), this?.user?.name.orEmpty(), document, this?.series?.id,
    this?.image_urls?.medium ?: this?.image_urls?.square_medium, this?.work(),
)

// 图片缺失不阻塞正文。只有用过站点接口的章节需要随网页 Cookie 一起失效。
internal suspend fun AppApi.readOnlineNovel(
    id: Long,
    current: () -> Boolean,
    siteCurrent: () -> Boolean,
    readHtml: (ResponseBody) -> String,
    withSite: suspend (suspend (PixivWebApi) -> NovelDocument) -> NovelDocument,
): LoadedNovel = withContext(Dispatchers.IO) {
    require(id > 0)
    fun checkConnection() {
        ensureActive()
        check(current())
    }
    checkConnection()
    val detail = getNovel(id).novel
    checkConnection()
    val html = getNovelHtml(id).use(readHtml)
    checkConnection()
    val uploaded = html.contains("[uploadedimage:")
    val parsed = if (uploaded) null else parseOnlineNovel(html, null)
    val needsWeb = parsed == null || parsed.blocks.any { it is NovelBlock.Image && it.url.startsWith("pixivimage:") }
    val document = if (!needsWeb) requireNotNull(parsed) else withSite { web ->
        fun checkSite() {
            checkConnection()
            check(siteCurrent())
        }
        checkSite()
        val content = parsed ?: run {
            val images = optionalNovelImage { web.getNovelWeb(id).body }
            parseOnlineNovel(html, images?.textEmbeddedImages)
        }
        resolvePixivImages(
            content,
            web = { checkSite(); optionalNovelImage { web.getWebIllust(it).body } },
            detail = { checkSite(); optionalNovelImage { getIllust(it).illust } },
        )
    }
    checkConnection()
    LoadedNovel(detail, document) { current() && (!needsWeb || siteCurrent()) }.also { check(it.current()) }
}
