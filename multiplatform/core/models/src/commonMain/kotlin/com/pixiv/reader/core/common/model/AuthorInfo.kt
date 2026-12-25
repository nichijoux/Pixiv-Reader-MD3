package com.pixiv.reader.core.common.model

/** 用户头部与作品批量下载只依赖展示字段，不持有网络响应。 */
data class AuthorInfo(
    val id: Long,
    val name: String?,
    val account: String?,
    val avatar: String?,
    val comment: String?,
    val counts: AuthorCounts? = null,
) {
    val hasNoWorks: Boolean
        get() = counts?.let { it.illustrations == 0 && it.manga == 0 && it.novels == 0 } == true
}

data class AuthorCounts(
    val illustrations: Int,
    val manga: Int,
    val novels: Int?,
    val bookmarks: Int,
    val following: Int?,
)
