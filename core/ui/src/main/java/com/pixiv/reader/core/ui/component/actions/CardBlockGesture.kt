package com.pixiv.reader.core.ui.component.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.R

internal class CardBlockRules(
    private val blockedIds: Set<String> = emptySet(),
    private val blockedUserIds: Set<Long> = emptySet(),
    private val mutedTags: Set<String> = emptySet(),
) {
    fun blocks(illust: Illust): Boolean =
        blocks("illust", illust.id, illust.user?.id, illust.is_muted == true, illust.tags.orEmpty()) { it.name }

    inline fun <T> blocks(
        type: String,
        id: Long,
        authorId: Long?,
        serverMuted: Boolean,
        tags: List<T>,
        tagName: (T) -> String?,
    ): Boolean = serverMuted ||
        (blockedIds.isNotEmpty() && "$type:$id" in blockedIds) ||
        (authorId != null && authorId > 0L && authorId in blockedUserIds) ||
        (mutedTags.isNotEmpty() && tags.any { tagName(it)?.trim()?.lowercase() in mutedTags })

    companion object {
        val Empty = CardBlockRules()
    }
}

/**
 * 屏蔽态首次点击改为「临时显示」且不透传原点击；已临时显示后再点击只弹提示，因为卡片仍在屏蔽名单内，
 * 直开详情会被拦下（需先长按菜单取消屏蔽）。长按则弹全局动作菜单（稍后再看/屏蔽）。
 */
@Composable
internal fun rememberCardBlockGesture(
    targetType: String,
    targetId: Long,
    title: () -> String?,
    payload: () -> String?,
    onClick: () -> Unit,
    coverUrl: () -> String? = { null },
    authorId: Long? = null,
    authorName: () -> String? = { null },
    tags: List<String> = emptyList(),
    serverMuted: Boolean = false,
    illust: Illust? = null,
    isBookmarked: Boolean? = false,
): CardBlockGesture {
    val controller = LocalCardActionsHost.current
    val resources = LocalResources.current
    val rawBlocked by remember(controller, targetType, targetId, authorId, serverMuted, tags) {
        derivedStateOf {
            val rules = controller?.blockRules ?: CardBlockRules.Empty
            rules.blocks(targetType, targetId, authorId, serverMuted, tags) { it }
        }
    }
    // 屏蔽态变化时自然重置临时显示标记，避免重新屏蔽后沿用上次 revealed=true（且无需起协程）
    var revealed by remember(targetType, targetId, rawBlocked) { mutableStateOf(false) }
    val state = when {
        !rawBlocked -> CardMaskState.NONE
        revealed -> CardMaskState.REVEALED
        else -> CardMaskState.MASKED
    }
    return CardBlockGesture(
        state = state,
        onClick = {
            when {
                !rawBlocked -> onClick()
                revealed -> controller?.showMessage(
                    resources.getString(R.string.card_msg_blocked_no_detail),
                )
                else -> revealed = true
            }
        },
        onLongClick = controller?.let { c ->
            {
                c.show(
                    CardActionTarget(
                        targetType = targetType,
                        targetId = targetId,
                        title = title(),
                        payloadProvider = payload,
                        coverUrl = coverUrl(),
                        authorId = authorId,
                        authorName = authorName(),
                        tags = tags,
                        illust = illust,
                        isBookmarked = isBookmarked,
                    ),
                )
            }
        },
    )
}
