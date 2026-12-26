package com.pixiv.reader.core.network.feed

import com.pixiv.api.network.AppApi

suspend fun AppApi.workComments(novel: Boolean, id: Long, cursor: String?, parent: Long?) = when {
    cursor != null -> getNextComments(cursor)
    parent != null -> getCommentReplies(if (novel) "novel" else "illust", parent)
    novel -> getNovelComments(id)
    else -> getIllustComments(id)
}

suspend fun AppApi.publishComment(novel: Boolean, id: Long, text: String, parent: Long?, stamp: Long?) {
    require(id > 0 && if (stamp == null) text.isNotBlank() else stamp > 0 && text.isEmpty())
    if (novel) postNovelComment(id, text, parent, stamp) else postIllustComment(id, text, parent, stamp)
}
