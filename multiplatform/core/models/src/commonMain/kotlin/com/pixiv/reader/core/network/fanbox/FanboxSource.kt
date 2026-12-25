package com.pixiv.reader.core.network.fanbox

class FanboxLoginRequired : IllegalStateException()

data class FanboxArticle(
    val post: FanboxPostPreview,
    val sections: List<FanboxSection>,
    val bodyFallback: Boolean,
)

interface FanboxSource {
    suspend fun posts(cursor: String?): FanboxFeedPage?
    suspend fun creators(): List<FanboxCreatorPreview>
    suspend fun article(postId: String): FanboxArticle
    suspend fun plans(creator: String): List<FanboxPlanPreview>
    suspend fun replies(postId: String): List<FanboxCommentPreview>?
}
