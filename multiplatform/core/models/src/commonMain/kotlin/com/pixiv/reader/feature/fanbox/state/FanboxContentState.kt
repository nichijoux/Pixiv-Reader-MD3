package com.pixiv.reader.feature.fanbox.state

import com.pixiv.reader.core.network.fanbox.FanboxCommentPreview
import com.pixiv.reader.core.network.fanbox.FanboxPlanPreview
import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.core.network.fanbox.FanboxSection

/** 正文取不到时退回元数据（[Loaded.bodyFallback]），页面不塌。 */
sealed interface FanboxPostState {
    data object Loading : FanboxPostState
    data object Filtered : FanboxPostState
    data object LoginRequired : FanboxPostState

    data class Loaded(
        val post: FanboxPostPreview,
        val sections: List<FanboxSection>,
        val bodyFallback: Boolean = false,
    ) : FanboxPostState

    data class Error(val message: String? = null) : FanboxPostState

    val postOrNull: FanboxPostPreview?
        get() = (this as? Loaded)?.post
}

/** 仅受限帖加载。 */
sealed interface FanboxPlansState {
    data object Idle : FanboxPlansState

    data object Loading : FanboxPlansState

    data class Loaded(val items: List<FanboxPlanPreview>) : FanboxPlansState

    data class Error(val message: String? = null) : FanboxPlansState
}

/** [Locked] = 赞助门槛拦截（PLEDGE_INSUFFICIENT），按锁定展示而非报错。 */
sealed interface FanboxCommentsState {
    data object Loading : FanboxCommentsState

    data class Loaded(val items: List<FanboxCommentPreview>) : FanboxCommentsState

    data object Locked : FanboxCommentsState

    data class Error(val message: String? = null) : FanboxCommentsState
}
