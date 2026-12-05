package com.pixiv.api.model

import java.io.Serializable

data class WebResponse<T>(
    val error: Boolean? = null,
    val message: String? = null,
    val body: T? = null,
) : Serializable

data class WebIllust(
    val id: Long = 0L,
    val title: String? = null,
    val alt: String? = null,
    val description: String? = null,
    val createDate: String? = null,
    val updateDate: String? = null,
    val illustType: Int? = null,
    val pageCount: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val url: String? = null,
    val url_s: String? = null,
    val url_sm: String? = null,
    val url_w: String? = null,
    val urls: Map<String, String?>? = null,
    val images: Any? = null,
    val userId: Long = 0L,
    val userName: String? = null,
    val profileImageUrl: String? = null,
    val restrict: Int? = null,
    val xRestrict: Int? = null,
    val sl: Int? = null,
    val aiType: Int = 0,
    val isBookmarkable: Boolean? = null,
    val isUnlisted: Boolean? = null,
    val isMasked: Boolean? = null,
    val bookmarkData: Any? = null,
) : Serializable

data class WebUserDetail(
    val userId: String? = null,
    val name: String? = null,
    val image: String? = null,
    val imageBig: String? = null,
    val premium: Boolean? = null,
    val isFollowed: Boolean? = null,
    val isMypixiv: Boolean? = null,
    val isBlocking: Boolean? = null,
    val followedBack: Boolean? = null,
    val canSendMessage: Boolean? = null,
    val background: WebUserBackground? = null,
    val following: Int? = null,
    val mypixivCount: Int? = null,
    val comment: String? = null,
    val webpage: String? = null,
    val social: Map<String, WebSocialLink>? = null,
    val official: Boolean? = null,
    val publisher: Boolean? = null,
) : Serializable

data class WebUserBackground(
    val url: String? = null,
    val isPrivate: Boolean? = null,
) : Serializable

data class WebSocialLink(
    val url: String? = null,
) : Serializable

data class WebIllustPage(
    val width: Int = 0,
    val height: Int = 0,
) : Serializable

// ── 拉黑 ────────────────────────────────────────────────────────────────────

/** /ajax/block/save 请求体，action 只接受 block / unblock */
data class BlockSaveRequest(
    val user_id: String,
    val action: String,
) : Serializable

// ── 网页小说详情（/ajax/novel/{id}） ──────────────────────────────────────────

data class WebNovel(
    val id: Long = 0L,
    val title: String? = null,
    val userId: Long = 0L,
    val userName: String? = null,
    val content: String? = null,
    val coverUrl: String? = null,
    val xRestrict: Int = 0,
    /** 正文嵌入图片：key 为正文标记内容（如 `01.png`），value 为图片信息 */
    val textEmbeddedImages: Map<String, WebEmbeddedImage?>? = null,
    val characterCount: Int = 0,
    val wordCount: Int = 0,
    val readingTime: Int = 0,
) : Serializable

/** 正文嵌入图片信息（key 为 novelImageId，如 `21921763`）。 */
data class WebEmbeddedImage(
    val novelImageId: String? = null,
    val sl: String? = null,
    /** 各尺寸 URL：240mw / 480mw / 1200x1200 / 128x128 / original。 */
    val urls: Map<String, String?>? = null,
    /** 部分响应直接给 url 字段。 */
    val url: String? = null,
    val width: Int = 0,
    val height: Int = 0,
) : Serializable
