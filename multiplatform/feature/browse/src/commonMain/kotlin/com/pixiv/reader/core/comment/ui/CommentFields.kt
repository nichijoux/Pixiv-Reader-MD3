package com.pixiv.reader.core.comment.ui

import com.pixiv.reader.shared.Comment
import com.pixiv.reader.shared.Sticker as Stamp

internal val Comment.bodyText get() = text
internal val Comment.authorId get() = author.id.takeIf { it > 0L }
internal val Comment.authorName get() = author.name.takeIf { it.isNotBlank() }
internal val Comment.authorIcon get() = author.avatar
internal val Comment.hasReplies get() = replies
internal val Comment.parentName get() = replyTo
internal val Comment.stampUrl get() = stamp
internal val Stamp.pickerId get() = id
internal val Stamp.pickerUrl get() = url
