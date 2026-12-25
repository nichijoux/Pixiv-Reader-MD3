package com.pixiv.reader.core.comment.state

interface CommentData<C : Any> {
    val C.commentId: Long
    val C.postedAt: String?
    val C.bodyText: String
    val C.authorId: Long?
    val C.authorName: String?
}

/** 客户端排序，子回复不参与；NEWEST_FIRST 与 pixiv 官方 API 返回顺序一致。 */
enum class CommentSortOrder { NEWEST_FIRST, OLDEST_FIRST }

/**
 * [date] 为 ISO 8601 字符串，字典序即时间序；缺失日期用空串兜底（降序排最后、升序排最前），
 * 与 FollowUserSorter 对 create_date 的处理一致。
 */
fun <T> sortCommentsForDisplay(
    list: List<T>,
    order: CommentSortOrder,
    date: (T) -> String?,
): List<T> =
    when (order) {
        CommentSortOrder.NEWEST_FIRST -> list.sortedByDescending { date(it).orEmpty() }
        CommentSortOrder.OLDEST_FIRST -> list.sortedBy { date(it).orEmpty() }
    }
