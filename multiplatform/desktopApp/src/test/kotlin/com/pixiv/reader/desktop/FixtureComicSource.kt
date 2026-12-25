package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.model.*
import com.pixiv.reader.core.network.comic.ComicSource

/** 测试漫画站只走样例数据，任何读取真实会话的操作都不应发生。 */
internal object FixtureComicSource : ComicSource {
    private val tile = ComicTile(42L, "窗边的海", "星野", "fixture", 6)
    override suspend fun front() = ComicFront(
        listOf(ComicPromotion(1, "/works/42", "fixture", 280, 146)),
        (1L..12L).map { tile.copy(id = it, title = "窗边的海 · $it") },
    )
    override suspend fun labels() = listOf("全部", "日常")
    override suspend fun rankings(label: String, weekly: Boolean) =
        listOf(tile.copy(title = label + if (weekly) "周榜作品" else "热门作品"))
    override suspend fun find(text: String, page: Int) = listOf(tile.copy(title = "查找 $text"))
    override suspend fun work(id: Long) = ComicDetails(
        id, tile.title, tile.author, tile.cover, 6, 3248, listOf(ComicLabel("日常", "#67B3CC")),
        listOf(ComicLabel("海边")), "与邻居一起种下的花。<br>夏天开始了。", null,
    )
    override suspend fun chapters(id: Long, ascending: Boolean) = (1L..6L).map { number ->
        ComicChapterEntry("readable", ComicChapter(number, "第 $number 话", null, number < 3, "/viewer/stories/$number"))
    }
}
