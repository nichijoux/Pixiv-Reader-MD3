package com.pixiv.reader.shared

import com.pixiv.reader.core.network.fanbox.FanboxCommentPreview
import com.pixiv.reader.core.network.fanbox.FanboxCreatorPreview
import com.pixiv.reader.core.network.fanbox.FanboxFeedPage
import com.pixiv.reader.core.network.fanbox.FanboxPlanPreview
import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.core.network.fanbox.FanboxSection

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
