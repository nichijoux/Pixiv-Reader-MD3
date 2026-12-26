package com.pixiv.reader.core.ui.component.actions

import androidx.compose.runtime.compositionLocalOf
import com.pixiv.reader.core.common.config.FeedFilter
import androidx.compose.runtime.getValue
import com.pixiv.reader.core.common.config.matchesBlock
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.CardResources
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 屏蔽遮罩三态，互斥（勿拆成双 Boolean）；MASKED = 模糊 + 全遮罩，REVEALED = 内容可见 + 已屏蔽角标。
 */
enum class CardMaskState(val isMasked: Boolean, val isRevealed: Boolean) {
    NONE(false, false),

    MASKED(true, false),

    REVEALED(false, true),
}

class CardBlockGesture(
    val state: CardMaskState,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)?,
)

/** 揭开遮罩仅改变预览。目标或规则变化时清空，第二次点按仍要求先解除屏蔽。 */
@Composable
fun rememberBlockedCard(
    key: String,
    blocked: Boolean,
    onClick: () -> Unit,
    onBlocked: () -> Unit,
    onLongClick: (() -> Unit)?,
): CardBlockGesture {
    var revealed by remember(key, blocked) { mutableStateOf(false) }
    val state = when {
        !blocked -> CardMaskState.NONE
        revealed -> CardMaskState.REVEALED
        else -> CardMaskState.MASKED
    }
    return CardBlockGesture(state, {
        when (state) {
            CardMaskState.NONE -> onClick()
            CardMaskState.MASKED -> revealed = true
            CardMaskState.REVEALED -> onBlocked()
        }
    }, onLongClick)
}

/**
 * 三卡共用遮罩：ImageScrim 深色底保证白字对比度不随封面亮度变化。
 *
 * 遮罩绘制在最上层并持有全部点击手势（Compose 命中测试最上层优先），模糊内容层里的标签 chip / 作者行 /
 * 收藏按钮等 clickable 在屏蔽期间收不到事件，防止「透过遮罩点标签跳搜索 / 进作者主页」。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BlockedOverlay(
    resources: CardResources,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .background(ImageScrim)
            .let { base ->
                if (onClick != null) {
                    base.combinedClickable(
                        onClick = onClick,
                        onLongClick = onLongClick,
                        onLongClickLabel = onLongClick?.let { resources.menu() },
                    )
                } else {
                    base
                }
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Block,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(Sizes.s28),
        )
        Text(
            text = resources.blocked(),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = resources.revealHint(),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

/** 临时显示态角标：与 AI / 页码角标同风格，持续提示该卡片仍在屏蔽名单内（点击不打开详情）。 */
@Composable
internal fun BlockedRevealBadge(resources: CardResources) {
    Surface(
        color = ImageScrim,
        shape = AppShapes.small,
    ) {
        Text(
            text = resources.blocked(),
            modifier = Modifier.padding(horizontal = Spacing.sm, vertical = 3.dp),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
        )
    }
}

val LocalFeedFilter = compositionLocalOf { FeedFilter() }
val LocalCardBlockRules = compositionLocalOf { CardBlockRules.Empty }

class CardBlockRules(
    private val blockedIds: Set<String> = emptySet(),
    private val blockedUserIds: Set<Long> = emptySet(),
    val mutedTags: Set<String> = emptySet(),
) {
    constructor(rules: FeedFilter) : this(rules.blockedWorks, rules.blockedUsers, rules.mutedTags)

    fun blocked(key: String) = key in blockedIds
    fun authorBlocked(id: Long) = id in blockedUserIds

    fun <T> blocks(
        type: String,
        id: Long,
        authorId: Long?,
        serverMuted: Boolean,
        tags: List<T>,
        tagName: (T) -> String?,
    ): Boolean = matchesBlock(
        serverMuted, if (blockedIds.isEmpty()) null else "$type:$id", authorId, tags,
        blockedIds, blockedUserIds, mutedTags, normalized = true, tagName,
    )

    companion object {
        val Empty = CardBlockRules()
    }
}
