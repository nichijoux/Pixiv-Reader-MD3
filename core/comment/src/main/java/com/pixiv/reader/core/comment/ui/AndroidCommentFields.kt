package com.pixiv.reader.core.comment.ui

import com.pixiv.reader.core.comment.state.AndroidCommentData
import com.pixiv.reader.core.comment.state.CommentData
import com.pixiv.api.model.Comment
import com.pixiv.api.model.Stamp

internal object AndroidCommentFields : CommentFields<Comment, Stamp>, CommentData<Comment> by AndroidCommentData {
    override val Comment.authorIcon get() = user?.profile_image_urls?.best()
    override val Comment.hasReplies get() = has_replies
    override val Comment.parentName get() = parent_comment?.user?.name
    override val Comment.stampUrl get() = stamp?.stamp_url
    override val Stamp.pickerId get() = stamp_id
    override val Stamp.pickerUrl get() = stamp_url
    override fun createEditor(): CommentEditor = EmoteFieldHandle()
}
