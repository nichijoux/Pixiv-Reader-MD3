package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.shared.Work
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent

data class CreatorProfile(
    val id: Long,
    val name: String,
    val avatarUrl: String?,
    val covers: List<String> = emptyList(),
    val isFollowed: Boolean = false,
)

fun Work.creatorProfile(accepts: (Work) -> Boolean) = CreatorProfile(
    id = creator.id, name = creator.name, avatarUrl = creator.avatar, isFollowed = creator.followed,
    covers = previews.orEmpty().mapNotNull { item -> if (accepts(item)) item.cardCover ?: item.cover else null },
)

@Composable
fun CreatorProfileLayout(
    profile: CreatorProfile,
    followed: Boolean?,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    followEnabled: Boolean = true,
    image: CardImage = pixivCardResources.image,
) {
    var local by remember(profile.id, profile.isFollowed) { mutableStateOf(profile.isFollowed) }
    val active = followed ?: local
    val hasCovers = profile.covers.isNotEmpty()
    val cardInteraction = remember { MutableInteractionSource() }
    val followInteraction = remember { MutableInteractionSource() }
    val overFollow by followInteraction.collectIsHoveredAsState()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(interactionSource = cardInteraction, indication = null, onClick = onClick),
    ) {
        Column {
            if (hasCovers) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp),
                ) {
                    profile.covers.take(3).forEach { url ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        ) {
                            image(url, null, Modifier.fillMaxSize())
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.mdPlus,
                        end = Spacing.mdPlus,
                        top = if (hasCovers) 0.dp else Spacing.md,
                        bottom = Spacing.md,
                    ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = if (hasCovers) Modifier.offset(y = (-24).dp) else Modifier) {
                    image(
                        profile.avatarUrl,
                        profile.name,
                        Modifier
                            .size(if (hasCovers) Sizes.s64 else Sizes.s48)
                            .clip(CircleShape)
                            .border(2.dp, resolveAccent(SettingAccentViolet), CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                }
                Spacer(Modifier.width(Spacing.md))
                Text(
                    text = profile.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                FollowPillButton(
                    isFollowed = active,
                    enabled = followEnabled,
                    interactionSource = followInteraction,
                    onClick = {
                        if (followed == null) local = !active
                        onToggle(!active)
                    },
                )
            }
        }
        // 进入关注按钮时鼠标没有离开父卡。保持反馈订阅，移回卡内即可恢复高亮。
        Spacer(
            Modifier.matchParentSize()
                .drawWithContent { if (!overFollow) drawContent() }
                .indication(cardInteraction, LocalIndication.current),
        )
    }
}
