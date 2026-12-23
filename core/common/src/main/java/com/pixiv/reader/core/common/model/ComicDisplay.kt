package com.pixiv.reader.core.common.model

/** 展示层仅需要站点返回的可见字段。会话、传输模型与阅读入口由各自的宿主处理。 */
data class ComicTile(
    val id: Long,
    val title: String?,
    val author: String?,
    val cover: String?,
    val storiesCount: Int,
)

data class ComicPromotion(val id: Long, val url: String?, val imageUrl: String?, val width: Int, val height: Int)
data class ComicFront(val banners: List<ComicPromotion>, val recentWorks: List<ComicTile>)
data class ComicLabel(val name: String?, val color: String? = null)
data class ComicChapter(
    val id: Long,
    val numberingTitle: String?,
    val subTitle: String?,
    val isReadable: Boolean,
    val viewerPath: String?,
)
data class ComicChapterEntry(val state: String?, val episode: ComicChapter?)
data class ComicDetails(
    val id: Long,
    val name: String?,
    val author: String?,
    val coverUrl: String?,
    val storiesCount: Int,
    val likeCount: Int,
    val categories: List<ComicLabel>,
    val tags: List<ComicLabel>,
    val description: String?,
    val firstEpisode: ComicChapter?,
)
