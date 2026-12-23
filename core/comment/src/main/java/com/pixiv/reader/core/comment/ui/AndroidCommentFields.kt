package com.pixiv.reader.core.comment.ui

import com.pixiv.api.model.Comment
import com.pixiv.api.model.Stamp

internal object AndroidCommentFields : CommentFields<Comment, Stamp> {
    override val Comment.commentId get() = id
    override val Comment.postedAt get() = date
    override val Comment.bodyText get() = comment.orEmpty()
    override val Comment.authorId get() = user?.id
    override val Comment.authorName get() = user?.name
    override val Comment.authorIcon get() = user?.profile_image_urls?.best()
    override val Comment.hasReplies get() = has_replies
    override val Comment.parentName get() = parent_comment?.user?.name
    override val Comment.stampUrl get() = stamp?.stamp_url
    override val Stamp.pickerId get() = stamp_id
    override val Stamp.pickerUrl get() = stamp_url
    override fun createEditor(): CommentEditor = EmoteFieldHandle()
}
