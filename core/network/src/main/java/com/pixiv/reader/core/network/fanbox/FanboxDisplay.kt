package com.pixiv.reader.core.network.fanbox

const val FANBOX_WEB_URL = "https://www.fanbox.cc/"

data class FanboxActor(val userId: String?, val name: String?, val iconUrl: String?)
data class FanboxPostPreview(
    val id: String,
    val title: String?,
    val creatorId: String?,
    val user: FanboxActor?,
    val publishedDatetime: String?,
    val feeRequired: Int,
    val isRestricted: Boolean,
    val hasAdultContent: Boolean,
    val coverUrl: String,
    val excerpt: String?,
    val tags: List<String>?,
    val likeCount: Int,
    val commentCount: Int,
)
data class FanboxCreatorPreview(
    val creatorId: String?,
    val user: FanboxActor?,
    val description: String?,
    val category: String?,
    val isSupported: Boolean,
    val isFollowed: Boolean,
    val hasAdultContent: Boolean,
    val previews: List<String?>,
)
data class FanboxPlanPreview(val title: String?, val description: String?, val fee: Int)
data class FanboxCommentPreview(
    val user: FanboxActor?,
    val body: String?,
    val createdDatetime: String?,
    val replies: List<FanboxCommentPreview> = emptyList(),
)
data class FanboxSpan(val offset: Int, val length: Int, val url: String? = null)

sealed interface FanboxSection {

    /** 段落文本，[links] 与 [boldSpans] 使用 UTF-16 下标区间。 */
    data class Paragraph(
        val text: String,
        val links: List<FanboxSpan> = emptyList(),
        val boldSpans: List<FanboxSpan> = emptyList(),
    ) : FanboxSection

    data class Header(val text: String) : FanboxSection

    data class Image(
        val url: String?,
        val thumbnailUrl: String?,
        val width: Int,
        val height: Int,
    ) : FanboxSection

    data class File(val name: String?, val size: Long, val url: String?) : FanboxSection

    data class Embed(val label: String?, val url: String?) : FanboxSection
}
