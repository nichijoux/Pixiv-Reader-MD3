package com.pixiv.reader.feature.comic.ui

import androidx.compose.runtime.collectAsState
import com.pixiv.reader.feature.comic.state.ComicWorkController
import com.pixiv.reader.core.common.model.ComicChapter
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.ui.component.card.IconCount
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.floatingDetailActionsEnabled
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.comic.state.ComicChaptersPage
import com.pixiv.reader.feature.comic.state.canRead
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource
import kotlinx.coroutines.launch

@Composable
fun ComicWorkPage(
    controller: ComicWorkController,
    onBack: () -> Unit,
    onRead: (ComicChapter) -> Unit,
    formatLikes: (Int) -> String,
    parseColor: (String) -> Color?,
    onLocked: (String) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val work by controller.work.result.collectAsState()
    val episodes by controller.chapters.collectAsState()
    val locked = stringResource(Res.string.comic_locked_toast)
    ComicWorkLayout(
        onBack = onBack, work = work, episodes = episodes,
        onOpenReader = { id ->
            val first = (controller.work.result.value as? LoadState.Content)?.data?.firstEpisode
            val chapter = controller.chapters.value.readableChapter(id, first)
            if (chapter == null) onLocked(locked) else onRead(chapter)
        },
        retry = controller::retry, toggleOrder = controller::toggleOrder,
        formatLikes = formatLikes, parseColor = parseColor,
        onLocked = onLocked, snackbarHost = snackbarHost,
    )
}

/** 免费章节点进阅读器，付费章节只提示锁定（服务端 sales_type 决定）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ComicWorkLayout(
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit,
    work: LoadState<ComicDetails>,
    episodes: ComicChaptersPage,
    retry: () -> Unit,
    toggleOrder: () -> Unit,
    formatLikes: (Int) -> String,
    parseColor: (String) -> Color?,
    onLocked: (String) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    Scaffold(
        topBar = {
            BackTopAppBar(
                title = (work as? LoadState.Content)?.data?.name.orEmpty().ifEmpty { stringResource(Res.string.comic_title) },
                onBack = onBack,
            )
        },
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        when (val currentWork = work) {
            LoadState.Loading -> LoadingBox(Modifier.padding(padding))
            is LoadState.Error -> ErrorBox(
                message = currentWork.message,
                onRetry = retry,
                modifier = Modifier.padding(padding),
            )
            is LoadState.Content -> AdaptiveContentBox(modifier = Modifier.padding(padding).fillMaxSize()) {
                ComicWorkDetailContent(
                    data = currentWork.data,
                    episodes = episodes,
                    formatLikes = formatLikes, parseColor = parseColor, onLocked = onLocked,
                    onRetry = retry,
                    onToggleOrder = toggleOrder,
                    onOpenReader = onOpenReader,
                )
            }
        }
    }
}

@Composable
private fun ComicWorkDetailContent(
    data: ComicDetails,
    episodes: ComicChaptersPage,
    formatLikes: (Int) -> String,
    parseColor: (String) -> Color?,
    onLocked: (String) -> Unit,
    onRetry: () -> Unit,
    onToggleOrder: () -> Unit,
    onOpenReader: (Long) -> Unit,
) {
    // 文案在组合期解析（点击回调 lambda 内不可调 stringResource）
    val lockedToast = stringResource(Res.string.comic_locked_toast)
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    val haptic = rememberHapticCue()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val readFirst = data.firstEpisode?.let { episodes.readableChapter(it.id, it) }?.let { first ->
        DetailBottomAction(
            icon = Icons.AutoMirrored.Filled.MenuBook,
            label = stringResource(Res.string.comic_work_read_first),
            accent = SettingAccentBlue,
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onOpenReader(first.id)
            },
        )
    }
    val order = DetailBottomAction(
        icon = if (episodes.ascending) Icons.Filled.ArrowUpward else Icons.Filled.ArrowDownward,
        label = stringResource(if (episodes.ascending) Res.string.comic_work_order_asc else Res.string.comic_work_order_desc),
        enabled = episodes.loadState !is LoadState.Loading,
        accent = SettingAccentTeal,
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onToggleOrder()
        },
    )
    val floating = floatingDetailActionsEnabled
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val showTags = data.tags.isNotEmpty() || data.categories.isNotEmpty()
    val showDescription = remember(data.description) { !cleanComicDescription(data.description).isNullOrEmpty() }
    val chapters = DetailBottomAction(
        icon = Icons.AutoMirrored.Filled.List,
        label = stringResource(Res.string.comic_work_episodes),
        onClick = {
            val header = 1 + (if (showTags) 1 else 0) + (if (showDescription) 1 else 0)
            scope.launch { listState.animateScrollToItem(header) }
        },
    )
    DetailActionOverlay(listOfNotNull(readFirst, chapters, order)) { bottom ->
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.lg,
                end = Spacing.lg,
                bottom = Spacing.lg + bottom + navBarBottom,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "comic_work_header") { ComicWorkHeader(data, formatLikes) }
            if (showTags) {
                item(key = "comic_work_tags") { ComicTagRow(data, parseColor) }
            }
            if (showDescription) {
                item(key = "comic_work_desc") { ComicDescription(data) }
            }
            if (!floating && readFirst != null) {
                item(key = "comic_work_read_first") {
                    val readInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = readFirst.onClick,
                        interactionSource = readInteraction,
                        shape = AppShapes.pill,
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScale(readInteraction),
                    ) {
                        Text(readFirst.label)
                    }
                }
            }
            item(key = "comic_work_episodes_header") {
                ComicEpisodeHeader(if (floating) null else order)
            }
            when (val epState = episodes.loadState) {
                LoadState.Loading ->
                    item(key = "comic_work_episodes_loading") { LoadingBox() }
                is LoadState.Error ->
                    item(key = "comic_work_episodes_error") {
                        ErrorBox(message = epState.message, onRetry = onRetry)
                    }
                is LoadState.Content -> if (epState.data.isEmpty()) {
                    item(key = "comic_work_episodes_empty") {
                        EmptyBox(text = stringResource(Res.string.comic_empty_episodes))
                    }
                } else {
                    // 稳定 key 保证正序/倒序切换时 animateFeedItem 平滑重排生效
                    itemsIndexed(
                        items = epState.data,
                        key = { index, entry -> entry.episode?.id?.takeIf { it > 0L } ?: "locked-$index" },
                    ) { _, entry ->
                        ComicEpisodeRow(
                            entry = entry,
                            readable = entry.canRead(data.firstEpisode),
                            onOpenReader = onOpenReader,
                            onLocked = {
                                haptic(PixivHaptics.HapticCue.REJECT)
                                onLocked(lockedToast)
                            },
                            modifier = animateFeedItem(Modifier, motionScheme),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ComicEpisodeHeader(order: DetailBottomAction?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(Res.string.comic_work_episodes),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        if (order != null) {
            val orderInteraction = remember { MutableInteractionSource() }
            Surface(
                onClick = order.onClick,
                enabled = order.enabled,
                interactionSource = orderInteraction,
                shape = AppShapes.pill,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.pressScale(orderInteraction),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Icon(
                        imageVector = order.icon,
                        contentDescription = stringResource(Res.string.comic_work_order_cd),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.s16),
                    )
                    Text(
                        text = order.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** 封面 + 名称 / 作者 / 话数 / 点赞。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ComicWorkHeader(work: ComicDetails, formatLikes: (Int) -> String) {
    Row(verticalAlignment = Alignment.Top) {
        PixivImage(
            url = work.coverUrl,
            contentDescription = work.name,
            modifier = Modifier
                .width(120.dp)
                .aspectRatio(0.71f)
                .clip(AppShapes.card),
        )
        Column(Modifier.padding(start = Spacing.lg).weight(1f)) {
            Text(
                text = work.name.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = work.author.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.sm),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
                modifier = Modifier.padding(top = Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                IconCount(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    text = stringResource(Res.string.comic_stories_count, work.storiesCount),
                    iconTint = resolveAccent(SettingAccentTeal),
                )
                IconCount(
                    icon = Icons.Filled.Favorite,
                    text = stringResource(
                        Res.string.comic_likes_count,
                        formatLikes(work.likeCount),
                    ),
                    iconTint = resolveAccent(SettingAccentPink),
                )
            }
        }
    }
}

@Composable
private fun ComicTagRow(work: ComicDetails, parseColor: (String) -> Color?) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items(work.categories) { category ->
            // 服务端下发的是任意色值：解析失败或为空时回退主题容器色（不再硬编码 #888888）
            val parsedTagColor = remember(category.color) {
                runCatching {
                    category.color?.takeIf { it.isNotBlank() }
                        ?.let { parseColor(it) }
                }.getOrNull()
            }
            val tagColor = parsedTagColor ?: MaterialTheme.colorScheme.secondaryContainer
            // 文字色按底色亮度取反：亮度 > 0.179 时黑字/白字均 ≥4.5:1，避免服务端浅色分类上白字看不清
            val onTagColor = when {
                parsedTagColor == null -> MaterialTheme.colorScheme.onSecondaryContainer
                tagColor.luminance() > 0.179f -> Color(0xFF1B1B1B)
                else -> Color.White
            }
            ComicTagPill(
                text = category.name.orEmpty(),
                containerColor = tagColor,
                contentColor = onTagColor,
            )
        }
        items(work.tags) { tag ->
            ComicTagPill(
                text = tag.name.orEmpty(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ComicTagPill(text: String, containerColor: Color, contentColor: Color) {
    Surface(shape = AppShapes.pill, color = containerColor) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
        )
    }
}

@Composable
private fun ComicDescription(work: ComicDetails) {
    var expanded by rememberSaveable(work.id) { mutableStateOf(false) }
    var truncated by remember(work.id) { mutableStateOf(false) }
    val haptic = rememberHapticCue()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec()),
    ) {
        Text(
            text = cleanComicDescription(work.description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (expanded) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { result: TextLayoutResult ->
                if (!expanded) truncated = result.hasVisualOverflow
            },
            modifier = Modifier
                .clip(AppShapes.card)
                .clickable(enabled = truncated || expanded) {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    expanded = !expanded
                }
                .padding(Spacing.sm),
        )
        if (truncated || expanded) {
            TextButton(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    expanded = !expanded
                },
                contentPadding = PaddingValues(horizontal = Spacing.xs, vertical = Spacing.xxs),
                modifier = Modifier.align(Alignment.End),
            ) {
                Text(
                    text = stringResource(if (expanded) Res.string.detail_collapse else Res.string.detail_expand),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

/** 免费可点 / 付费锁定 / 未公开置灰三种态。 */
@Composable
private fun ComicEpisodeRow(
    entry: ComicChapterEntry,
    readable: Boolean,
    onOpenReader: (Long) -> Unit,
    onLocked: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val episode = entry.episode ?: return
    val unpublished = entry.state != "readable"
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        shape = AppShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier
            .fillMaxWidth()
            .then(if (!unpublished) Modifier.pressScale(interaction) else Modifier),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = interaction,
                    indication = LocalIndication.current,
                    enabled = !unpublished,
                ) {
                    if (readable) {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onOpenReader(episode.id)
                    } else {
                        onLocked()
                    }
                }
                .padding(horizontal = Spacing.md, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = episode.numberingTitle.orEmpty().ifEmpty { episode.subTitle.orEmpty() },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episode.subTitle?.takeIf { it.isNotEmpty() }?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(Spacing.sm))
            when {
                readable -> Unit
                unpublished -> Text(
                    text = stringResource(Res.string.comic_not_publishing),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = stringResource(Res.string.comic_locked_badge),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(14.dp),
                    )
                    Text(
                        text = stringResource(Res.string.comic_locked_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }
        }
    }
}
