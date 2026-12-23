package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** 直接读取宿主列表的字段，避免每次翻页复制全部评论和嵌套回复。操作回调保留原对象。 */
interface CommentFields<C : Any, S : Any> {
    val C.commentId: Long
    val C.postedAt: String?
    val C.bodyText: String
    val C.authorId: Long?
    val C.authorName: String?
    val C.authorIcon: String?
    val C.hasReplies: Boolean
    val C.parentName: String?
    val C.stampUrl: String?
    val S.pickerId: Long
    val S.pickerUrl: String?
    fun createEditor(): CommentEditor = ComposeCommentEditor()
}

interface CommentEditor {
    fun focus()
    fun blur()
    fun insertEmote(tag: String): String?

    @Composable
    fun Field(
        draft: String,
        onDraftChange: (String) -> Unit,
        hint: String,
        modifier: Modifier,
        mentionName: String?,
        onFieldActivated: () -> Unit,
        onSend: (() -> Unit)?,
    )
}
