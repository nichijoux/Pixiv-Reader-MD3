package com.pixiv.reader.core.comment.ui

import com.pixiv.api.model.Comment
import com.pixiv.api.model.Stamp

internal val Comment.bodyText get() = comment.orEmpty()
internal val Comment.authorId get() = user?.id
internal val Comment.authorName get() = user?.name
internal val Comment.authorIcon get() = user?.profile_image_urls?.best()
internal val Comment.hasReplies get() = has_replies
internal val Comment.parentName get() = parent_comment?.user?.name
internal val Comment.stampUrl get() = stamp?.stamp_url
internal val Stamp.pickerId get() = stamp_id
internal val Stamp.pickerUrl get() = stamp_url
