package com.pixiv.reader.core.comment.ui

import com.pixiv.reader.shared.Comment
import com.pixiv.reader.shared.Sticker as Stamp

internal object DesktopCommentFields : CommentFields<Comment, Stamp> {
    override val Comment.commentId get() = id
    override val Comment.postedAt get() = date
    override val Comment.bodyText get() = text
    override val Comment.authorId get() = author.id.takeIf { it > 0L }
    override val Comment.authorName get() = author.name.takeIf { it.isNotBlank() }
    override val Comment.authorIcon get() = author.avatar
    override val Comment.hasReplies get() = replies
    override val Comment.parentName get() = replyTo
    override val Comment.stampUrl get() = stamp
    override val Stamp.pickerId get() = id
    override val Stamp.pickerUrl get() = url
}
