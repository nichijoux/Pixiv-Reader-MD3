package com.pixiv.reader.core.comment.state

import com.pixiv.api.model.Comment

/** 客户端排序，子回复不参与；NEWEST_FIRST 与 pixiv 官方 API 返回顺序一致。 */
enum class CommentSortOrder { NEWEST_FIRST, OLDEST_FIRST }

/**
 * [Comment.date] 为 ISO 8601 字符串，字典序即时间序；缺失日期用空串兜底（降序排最后、升序排最前），
 * 与 FollowUserSorter 对 create_date 的处理一致。
 */
internal fun sortCommentsForDisplay(
    list: List<Comment>,
    order: CommentSortOrder,
): List<Comment> =
    when (order) {
        CommentSortOrder.NEWEST_FIRST -> list.sortedByDescending { it.date.orEmpty() }
        CommentSortOrder.OLDEST_FIRST -> list.sortedBy { it.date.orEmpty() }
    }
