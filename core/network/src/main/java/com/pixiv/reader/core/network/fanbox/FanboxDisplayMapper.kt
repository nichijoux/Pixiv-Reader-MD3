package com.pixiv.reader.core.network.fanbox

import com.pixiv.api.model.FanboxComment
import com.pixiv.api.model.FanboxCreator
import com.pixiv.api.model.FanboxPlan
import com.pixiv.api.model.FanboxPost
import com.pixiv.api.model.FanboxUser

private fun FanboxUser.actor() = FanboxActor(userId, name, iconUrl)

fun FanboxPost.postPreview() = FanboxPostPreview(
    id, title, creatorId, user?.actor(), publishedDatetime, feeRequired, isRestricted, hasAdultContent,
    coverUrl, excerpt.takeUnless { isRestricted }, tags?.filterNotNull(), likeCount, commentCount,
)

fun FanboxCreator.creatorPreview() = FanboxCreatorPreview(
    creatorId?.takeIf(String::isNotBlank), user?.actor(), description, category, isSupported, isFollowed, hasAdultContent,
    profileItems.orEmpty().filterNotNull().take(4).map { it.thumbnailUrl ?: it.imageUrl },
)

fun FanboxPlan.planPreview() = FanboxPlanPreview(title, description, fee)

// 站点返回一层内嵌回复，不展开额外层级。
fun FanboxComment.commentPreview() = FanboxCommentPreview(
    user?.actor(), body, createdDatetime,
    replies.orEmpty().filterNotNull().map { FanboxCommentPreview(it.user?.actor(), it.body, it.createdDatetime) },
)
