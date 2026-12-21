package com.pixiv.reader.core.ui.component.detail

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.TagChip
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.component.input.VerticalActionButton
import com.pixiv.reader.core.ui.component.text.CaptionExpandToggle
import com.pixiv.reader.core.ui.component.text.CaptionTranslateBlock
import com.pixiv.reader.core.ui.component.text.HtmlCaptionText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.extendedColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IllustInfoSection(
    illust: Illust?,
    strings: IllustDetailStrings,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenViewer: (Int) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    expandableIntro: Boolean,
    showActionRow: Boolean = true,
    onOpenIllust: (Long) -> Unit = {},
    onOpenNovel: (Long) -> Unit = {},
    onOpenBookmarkUsers: (() -> Unit)? = null,
) {
    if (illust == null) return
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = 18.dp)) {
        Text(
            text = illust.title.orEmpty(),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        val authorId = illust.user?.id
        Row(
            modifier = Modifier
                .padding(top = Spacing.mdPlus)
                .clip(AppShapes.cardSmall)
                .clickable(enabled = authorId != null) { authorId?.let(onOpenUser) }
                .padding(Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            UserAvatar(
                name = illust.user?.name,
                avatarUrl = illust.user?.profile_image_urls?.best(),
                modifier = Modifier.size(Sizes.s40),
            )
            Text(
                text = illust.user?.name.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            FollowPillButton(
                isFollowed = isAuthorFollowed,
                enabled = !isAuthorFollowing,
                onClick = onToggleFollowAuthor,
                compact = true,
                followText = strings.follow,
                followedText = strings.followed,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatMetricItem(
                icon = Icons.Filled.Visibility,
                value = formatCount((illust.total_view ?: 0).toLong()),
                label = strings.statView,
                modifier = Modifier.weight(1f),
                accent = SettingAccentBlue,
            )
            StatMetricItem(
                icon = Icons.Filled.Favorite,
                value = formatCount((illust.total_bookmarks ?: 0).toLong()),
                label = strings.statBookmark,
                modifier = Modifier.weight(1f),
                accent = SettingAccentPink,
                onClick = onOpenBookmarkUsers?.takeIf { (illust.total_bookmarks ?: 0) > 0 },
            )
            StatMetricItem(
                icon = Icons.Filled.Collections,
                value = "${illust.page_count}P",
                label = strings.statPages,
                modifier = Modifier.weight(1f),
                accent = SettingAccentAmber,
            )
        }
        val allTags = remember(illust.id, illust.tags) {
            illust.tags.orEmpty().mapNotNull { tag ->
                (tag.displayName ?: tag.name)?.takeIf { it.isNotBlank() }
            }
        }
        var tagsExpanded by rememberSaveable(illust.id) { mutableStateOf(false) }
        val maxCollapsedTags = 8
        val visibleTags = if (tagsExpanded || allTags.size <= maxCollapsedTags) {
            allTags
        } else {
            allTags.take(maxCollapsedTags)
        }
        if (allTags.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = Spacing.mdPlus),
                horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
            ) {
                visibleTags.forEach { tagName ->
                    TagChip(
                        text = "#$tagName",
                        onClick = { onSearchTag(tagName) },
                    )
                }
                if (allTags.size > maxCollapsedTags) {
                    TagChip(
                        text = if (tagsExpanded) {
                            strings.collapse
                        } else {
                            stringResource(R.string.detail_tags_more, allTags.size - maxCollapsedTags)
                        },
                        onClick = { tagsExpanded = !tagsExpanded },
                    )
                }
            }
        }
        if (showActionRow) {
            ActionButtonsRow(
                illustId = illust.id,
                isBookmarked = isBookmarked,
                isBookmarking = isBookmarking,
                onToggleBookmark = onToggleBookmark,
                onBookmarkLongClick = onBookmarkLongClick,
                onOpenViewer = { onOpenViewer(0) },
                onDownload = onDownload,
                onOpenComments = onOpenComments,
                strings = strings,
            )
        }
        val caption = illust.caption
        if (!caption.isNullOrBlank()) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            var truncated by remember { mutableStateOf(false) }
            val clamped = expandableIntro && !expanded
            HtmlCaptionText(
                html = caption,
                style = MaterialTheme.typography.bodyMedium.copy(textIndent = TextIndent(firstLine = 2.em)),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (clamped) 6 else Int.MAX_VALUE,
                overflow = if (clamped) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier
                    .padding(top = Spacing.mdPlus)
                    .animateContentSize(),
                onTextLayout = { layout: TextLayoutResult ->
                    // 仅截断态检测溢出（展开后 maxLines 为无限，hasVisualOverflow 恒为 false）
                    if (clamped) truncated = layout.hasVisualOverflow
                },
                onOpenIllust = onOpenIllust,
                onOpenNovel = onOpenNovel,
                onOpenUser = onOpenUser,
            )
            CaptionTranslateBlock(
                rawHtml = caption,
                expandToggle = if (expandableIntro && (truncated || expanded)) {
                    CaptionExpandToggle(
                        expanded = expanded,
                        expandLabel = strings.expand,
                        collapseLabel = strings.collapse,
                        onToggle = { expanded = !expanded },
                    )
                } else {
                    null
                },
                modifier = Modifier.padding(top = Spacing.smPlus),
            )
        }
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun ActionButtonsRow(
    illustId: Long,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onOpenViewer: () -> Unit,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    strings: IllustDetailStrings,
) {
    val favoriteBounceScale = rememberFavoriteBounceScale(illustId, isBookmarked)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        VerticalActionButton(
            icon = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            label = if (isBookmarked) strings.bookmarked else strings.bookmark,
            active = isBookmarked,
            enabled = !isBookmarking,
            onClick = onToggleBookmark,
            onLongClick = onBookmarkLongClick,
            modifier = Modifier.weight(1f),
            activeIconTint = MaterialTheme.extendedColors.favorite,
            accent = MaterialTheme.extendedColors.favorite,
            iconModifier = Modifier.graphicsLayer {
                scaleX = favoriteBounceScale
                scaleY = favoriteBounceScale
            },
        )
        VerticalActionButton(
            icon = Icons.Filled.Fullscreen,
            label = strings.fullscreen,
            active = false,
            enabled = true,
            onClick = onOpenViewer,
            modifier = Modifier.weight(1f),
            accent = SettingAccentViolet,
        )
        VerticalActionButton(
            icon = Icons.Filled.Download,
            label = strings.download,
            active = false,
            enabled = true,
            onClick = onDownload,
            modifier = Modifier.weight(1f),
            accent = SettingAccentBlue,
        )
        VerticalActionButton(
            icon = Icons.Filled.ModeComment,
            label = strings.comments,
            active = false,
            enabled = true,
            onClick = onOpenComments,
            modifier = Modifier.weight(1f),
            accent = SettingAccentTeal,
        )
    }
}
