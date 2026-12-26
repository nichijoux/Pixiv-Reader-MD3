package com.pixiv.reader.core.network.feed

import com.pixiv.api.model.Comment
import com.pixiv.api.model.Stamp
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.shared.CommentSource
import com.pixiv.reader.shared.Page
import com.pixiv.reader.shared.Work
import com.pixiv.api.network.AppApi

suspend fun AppApi.workComments(novel: Boolean, id: Long, cursor: String?, parent: Long?) = when {
    cursor != null -> getNextComments(cursor.also { pageAddress(it) })
    parent != null -> getCommentReplies(if (novel) "novel" else "illust", parent)
    novel -> getNovelComments(id)
    else -> getIllustComments(id)
}

suspend fun AppApi.publishComment(novel: Boolean, id: Long, text: String, parent: Long?, stamp: Long?) {
    require(id > 0 && if (stamp == null) text.isNotBlank() else stamp > 0 && text.isEmpty())
    if (novel) postNovelComment(id, text, parent, stamp) else postIllustComment(id, text, parent, stamp)
}

// 统一固定接口、回复层级和分页来源。原生输入框仍可持有完整评论对象。
class PixivComments<C : Any, S : Any>(
    private val requests: () -> AppRequests,
    private val comment: (Comment) -> C,
    private val stamp: (Stamp) -> S?,
) : CommentSource<C, S> {
    override suspend fun comments(work: Work, cursor: String?, parentId: Long?) = requests().invoke {
        val result = workComments(work.isNovel, work.id, cursor, parentId)
        Page(result.comments.orEmpty().filterNotNull().map(comment), result.next_url)
    }

    override suspend fun stickers() = requests().invoke { getStamps().stamps.orEmpty().filterNotNull().mapNotNull(stamp) }

    override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) = requests().invoke {
        require(work.isImage || work.isNovel)
        publishComment(work.isNovel, work.id, text, parentId, stamp)
    }

    override suspend fun deleteComment(commentId: Long, novel: Boolean): Unit = requests().invoke {
        deleteComment(if (novel) "novel" else "illust", commentId)
    }
}
