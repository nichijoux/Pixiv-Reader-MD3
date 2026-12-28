package com.pixiv.reader.core.comment.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.feedPhase
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 评论列表内容块（评论页与排行右栏评论区共用）：不含 Scaffold/TopAppBar，外壳由调用方决定；传入的都是 collect
 * 后的纯数据/回调（评论 VM 不进本组件）。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <C : Any, S : Any> CommentFields<C, S>.CommentListContent(
    comments: List<C>,
    rawCommentCount: Int,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMore: Boolean,
    sortOrder: CommentSortOrder = CommentSortOrder.NEWEST_FIRST,
    error: String?,
    replies: Map<Long, List<C>>,
    repliesLoading: Set<Long>,
    repliesFailed: Set<Long>,
    expandedReplies: Set<Long>,
    draft: String,
    replyTarget: C?,
    stamps: List<S>,
    emptyText: String,
    onLoadComments: () -> Unit,
    onLoadMoreComments: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onReply: (C, Long) -> Unit,
    onLoadReplies: (Long) -> Unit,
    onRetryReplies: (Long) -> Unit,
    onToggleRepliesExpanded: (Long) -> Unit,
    onDraftChange: (String) -> Unit,
    onPost: () -> Unit,
    onStampPick: (Long) -> Unit,
    ownUid: Long = 0L,
    onDeleteComment: ((Long) -> Unit)? = null,
    filteredCount: Int = 0,
    showFilteredComments: Boolean = false,
    onToggleShowFiltered: (() -> Unit)? = null,
    translations: Map<Long, String> = emptyMap(),
    translatingIds: Set<Long> = emptySet(),
    onTranslateComment: ((Long, String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
) {
    val texts = rememberUpdatedState(translations)
    val pending = rememberUpdatedState(translatingIds)
    val listState = rememberLazyListState()
    // 切换排序后列表整体翻转，滚回顶部避免视口内容跳变（首组合同样触发一次，无害）
    LaunchedEffect(sortOrder) { listState.scrollToItem(0) }
    val pagingGate = remember { CommentPagingGate() }
    val shouldLoadMore by remember(comments) {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            last >= comments.lastIndex - 3
        }
    }
    LaunchedEffect(shouldLoadMore, hasMore, isLoading, isLoadingMore, error, rawCommentCount, comments.size) {
        if (pagingGate.shouldLoad(
                nearEnd = shouldLoadMore,
                loading = isLoading,
                loadingMore = isLoadingMore,
                hasMore = hasMore,
                error = error,
                rawCount = rawCommentCount,
                shownCount = comments.size,
            )
        ) onLoadMoreComments()
    }
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    val navBarStyle = LocalBottomNavBarStyle.current
    val inputBarPadding = if (readOnly) 0.dp else if (navBarStyle == BottomNavBarStyle.FLOATING_CAPSULE) 84.dp else 76.dp

    Box(modifier = modifier.fillMaxSize()) {
        when (feedPhase(
            loading = isLoading,
            hasItems = rawCommentCount > 0 || comments.isNotEmpty() || (hasMore && !isLoading && error == null),
            hasError = error != null,
        )) {
            FeedPhase.LOADING -> CommentSkeleton(Modifier.fillMaxSize())
            FeedPhase.ERROR -> ErrorBox(
                message = error,
                onRetry = onLoadComments,
                modifier = Modifier.fillMaxSize(),
            )

            FeedPhase.EMPTY -> EmptyBox(
                text = emptyText,
                modifier = Modifier.fillMaxSize(),
            )

            FeedPhase.CONTENT -> LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // 底部留出输入条与系统导航栏高度，最后一条评论可滚到输入条上方不被遮挡
                contentPadding = PaddingValues(
                    bottom = inputBarPadding + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
            ) {
                if (filteredCount > 0 && onToggleShowFiltered != null) {
                    item(key = "filtered_banner") {
                        FilteredCommentsBanner(
                            filteredCount = filteredCount,
                            showingFiltered = showFilteredComments,
                            onToggle = onToggleShowFiltered,
                        )
                    }
                }
                items(comments, key = { it.commentId }) { comment ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateItem(
                                fadeInSpec = motionScheme.fastEffectsSpec<Float>(),
                                placementSpec = motionScheme.fastSpatialSpec<IntOffset>(),
                            ),
                    ) {
                        // 全宽列：保证分隔线横贯列表宽度
                        Column(modifier = Modifier.fillMaxWidth()) {
                            CommentRow(
                                comment = comment,
                                ownUid = ownUid,
                                onOpenUser = onOpenUser,
                                onReply = if (readOnly) null else { target -> onReply(target, comment.commentId) },
                                onDeleteComment = onDeleteComment,
                                replies = replies[comment.commentId].orEmpty(),
                                repliesLoaded = replies.containsKey(comment.commentId),
                                repliesLoading = repliesLoading.contains(comment.commentId),
                                repliesFailed = repliesFailed.contains(comment.commentId),
                                expanded = expandedReplies.contains(comment.commentId),
                                onLoadReplies = { onLoadReplies(comment.commentId) },
                                onRetryReplies = { onRetryReplies(comment.commentId) },
                                onToggleExpanded = { onToggleRepliesExpanded(comment.commentId) },
                                translations = texts,
                                translatingIds = pending,
                                onTranslateComment = onTranslateComment,
                            )
                            Spacer(Modifier.height(8.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        }
                    }
                }
                if (hasMore) {
                    item(key = "load_more") {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isLoadingMore) {
                                LoadingIndicator()
                            } else {
                                TextButton(onClick = {
                                    pagingGate.onManualLoad(rawCommentCount, comments.size)
                                    onLoadMoreComments()
                                }) {
                                    Text(stringResource(if (error != null) Res.string.retry else Res.string.load_more))
                                }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
        // 底部 overlay：按 LocalBottomNavBarStyle 切换贴边停靠或悬浮胶囊
        if (!readOnly) CommentInput(
            draft = draft,
            onDraftChange = onDraftChange,
            onPost = onPost,
            stamps = stamps,
            onStampPick = { stamp -> onStampPick(stamp.pickerId) },
            mentionName = replyTarget?.authorName,
            style = navBarStyle,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * 头像 + 昵称 + 时间 + 正文 + 树形子回复（最多 3 条，超出可展开）+ 回复入口。
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <C : Any, S : Any> CommentFields<C, S>.CommentRow(
    comment: C,
    ownUid: Long,
    onOpenUser: (Long) -> Unit,
    onReply: ((C) -> Unit)?,
    onDeleteComment: ((Long) -> Unit)?,
    replies: List<C>,
    repliesLoaded: Boolean,
    repliesLoading: Boolean,
    repliesFailed: Boolean,
    expanded: Boolean,
    onLoadReplies: () -> Unit,
    onRetryReplies: () -> Unit,
    onToggleExpanded: () -> Unit,
    translations: State<Map<Long, String>>,
    translatingIds: State<Set<Long>>,
    onTranslateComment: ((Long, String) -> Unit)?,
) {
    val bodyText = comment.bodyText.trim()
    CommentItemRow(
        comment = comment,
        displayBody = comment.bodyText,
        isMine = ownUid > 0L && comment.authorId == ownUid,
        avatarSize = Sizes.s36,
        contentStartPadding = Spacing.smPlus,
        nameStyle = MaterialTheme.typography.bodyMedium,
        bodyTopPadding = Spacing.xs,
        actionsTopPadding = Spacing.xsPlus,
        rowModifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
        onOpenUser = onOpenUser,
        onReply = onReply?.let { reply -> { reply(comment) } },
        onDelete = onDeleteComment?.let { cb -> { cb(comment.commentId) } },
        translations = translations,
        translatingIds = translatingIds,
        onTranslate = if (bodyText.isNotEmpty() && onTranslateComment != null) {
            { onTranslateComment(comment.commentId, bodyText) }
        } else {
            null
        },
    ) {
        if (comment.hasReplies) {
            LaunchedEffect(comment.commentId, repliesLoaded) {
                if (!repliesLoaded && !repliesFailed) onLoadReplies()
            }
            if (repliesFailed) {
                TextButton(onClick = onRetryReplies) { Text(stringResource(Res.string.retry)) }
            } else if (repliesLoading && replies.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.sm)
                        .clip(AppShapes.card)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(Spacing.smPlus),
                    contentAlignment = Alignment.Center,
                ) {
                    LoadingIndicator()
                }
            } else if (replies.isNotEmpty()) {
                val showAll = expanded || replies.size <= MAX_VISIBLE_REPLIES
                val visibleReplies = if (showAll) replies else replies.take(MAX_VISIBLE_REPLIES)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.sm)
                        .clip(AppShapes.card)
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = Spacing.smPlus, vertical = Spacing.sm),
                ) {
                    visibleReplies.forEachIndexed { index, reply ->
                        val parentName = reply.parentName
                        val prefix = if (!parentName.isNullOrBlank()) {
                            stringResource(Res.string.comment_reply_prefix, parentName)
                        } else {
                            null
                        }
                        val replyTrimmed = reply.bodyText.trim()
                        CommentItemRow(
                            comment = reply,
                            displayBody = if (prefix != null) prefix + reply.bodyText else reply.bodyText,
                            isMine = ownUid > 0L && reply.authorId == ownUid,
                            avatarSize = Sizes.s28,
                            contentStartPadding = Spacing.sm,
                            nameStyle = MaterialTheme.typography.labelMedium,
                            bodyTopPadding = Spacing.xxs,
                            actionsTopPadding = Spacing.xs,
                            onOpenUser = null,
                            onReply = onReply?.let { respond -> { respond(reply) } },
                            onDelete = onDeleteComment?.let { cb -> { cb(reply.commentId) } },
                            translations = translations,
                            translatingIds = translatingIds,
                            onTranslate = if (replyTrimmed.isNotEmpty() && onTranslateComment != null) {
                                { onTranslateComment(reply.commentId, replyTrimmed) }
                            } else {
                                null
                            },
                        )
                        if (index != visibleReplies.lastIndex) Spacer(Modifier.height(8.dp))
                    }
                    if (!showAll && replies.size > MAX_VISIBLE_REPLIES) {
                        Text(
                            text = stringResource(Res.string.comment_reply_expand, replies.size),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(top = Spacing.xsPlus)
                                .clip(AppShapes.small)
                                .clickable(onClick = onToggleExpanded)
                                .padding(vertical = Spacing.xxs),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <C : Any, S : Any> CommentFields<C, S>.CommentItemRow(
    comment: C,
    displayBody: String,
    isMine: Boolean,
    avatarSize: androidx.compose.ui.unit.Dp,
    contentStartPadding: androidx.compose.ui.unit.Dp,
    nameStyle: androidx.compose.ui.text.TextStyle,
    bodyTopPadding: androidx.compose.ui.unit.Dp,
    actionsTopPadding: androidx.compose.ui.unit.Dp,
    onOpenUser: ((Long) -> Unit)?,
    onReply: (() -> Unit)?,
    onDelete: (() -> Unit)?,
    translations: State<Map<Long, String>>,
    translatingIds: State<Set<Long>>,
    onTranslate: (() -> Unit)?,
    rowModifier: Modifier = Modifier,
    extraContent: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {},
) {
    val id = comment.commentId
    val translatedText = remember(id, translations) { derivedStateOf { translations.value[id] } }.value
    val isTranslating by remember(id, translatingIds) { derivedStateOf { id in translatingIds.value } }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val authorId = comment.authorId
    val openAuthor: (() -> Unit)? = if (onOpenUser != null && authorId != null && authorId > 0L) {
        { onOpenUser(authorId) }
    } else null
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .let { base ->
                if (isMine && onDelete != null) {
                    // 整行只响应长按，避免悬停头像、昵称和删除按钮时整条评论也亮起。
                    base.combinedClickable(
                        interactionSource = null,
                        indication = null,
                        onClick = {},
                        onLongClick = { showDeleteConfirm = true },
                    )
                } else {
                    base
                }
            }
            .then(rowModifier),
        verticalAlignment = Alignment.Top,
    ) {
        UserAvatar(
            name = comment.authorName,
            avatarUrl = comment.authorIcon,
            modifier = Modifier.size(avatarSize),
            onClick = openAuthor,
        )
        Column(modifier = Modifier.weight(1f).padding(start = contentStartPadding)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = comment.authorName ?: stringResource(Res.string.comment_anonymous_user),
                    style = nameStyle,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).let { name ->
                        if (openAuthor == null) name else name
                            .clip(AppShapes.small)
                            .clickable(onClick = openAuthor)
                            .padding(horizontal = Spacing.xs, vertical = Spacing.xxs)
                    },
                )
                Text(
                    text = formatCommentDate(comment.postedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            CommentText(text = displayBody, modifier = Modifier.padding(top = bodyTopPadding))
            if (!translatedText.isNullOrBlank()) {
                TranslatedCommentBox(text = translatedText, modifier = Modifier.padding(top = Spacing.xs))
            }
            comment.stampUrl?.takeIf { it.isNotBlank() }?.let { stampUrl ->
                PixivImage(
                    url = stampUrl,
                    contentDescription = stringResource(Res.string.comment_stamp_cd),
                    modifier = Modifier.padding(top = Spacing.xsPlus).size(120.dp).clip(AppShapes.small),
                    contentScale = ContentScale.Fit,
                )
            }
            Row(
                modifier = Modifier.padding(top = actionsTopPadding),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onReply != null) ReplyPill(text = stringResource(Res.string.comment_reply), onClick = onReply)
                if (onTranslate != null) {
                    TranslatePill(
                        translated = !translatedText.isNullOrBlank(),
                        loading = isTranslating,
                        onClick = onTranslate,
                    )
                }
                if (isMine && onDelete != null) {
                    Text(
                        text = stringResource(Res.string.common_delete),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .clip(AppShapes.pill)
                            .clickable { showDeleteConfirm = true }
                            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
                    )
                }
            }
            extraContent()
        }
    }
    if (showDeleteConfirm && onDelete != null) {
        ConfirmDialog(
            title = stringResource(Res.string.comment_delete_title),
            message = stringResource(Res.string.comment_delete_message),
            confirmText = stringResource(Res.string.common_delete),
            onConfirm = {
                showDeleteConfirm = false
                onDelete()
            },
            onDismiss = { showDeleteConfirm = false },
        )
    }
}

private const val MAX_VISIBLE_REPLIES = 3

@Composable
private fun ReplyPill(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
            .clip(AppShapes.pill)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
    )
}

@Composable
private fun TranslatePill(
    translated: Boolean,
    loading: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(AppShapes.pill)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(enabled = !loading, onClick = onClick)
            .padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp),
                strokeWidth = 1.5.dp,
            )
        } else {
            Icon(
                imageVector = Icons.Filled.Translate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(12.dp),
            )
        }
        Text(
            text = stringResource(
                when {
                    loading -> Res.string.translate_loading
                    translated -> Res.string.translate_hide
                    else -> Res.string.translate_action
                },
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TranslatedCommentBox(
    text: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(AppShapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f))
            .padding(horizontal = Spacing.smPlus, vertical = Spacing.xsPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        Text(
            text = stringResource(Res.string.translate_result_label),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun FilteredCommentsBanner(
    filteredCount: Int,
    showingFiltered: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xsPlus)
            .clip(AppShapes.card)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onToggle)
            .padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Icon(
            imageVector = Icons.Filled.FilterAlt,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(Sizes.s16),
        )
        Text(
            text = stringResource(
                if (showingFiltered) Res.string.comment_filtered_showing else Res.string.comment_filtered_hidden,
                filteredCount,
            ),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = stringResource(
                if (showingFiltered) Res.string.comment_filtered_action_hide else Res.string.comment_filtered_action_show,
            ),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/** `(xxx)` 文本表情 → 行内 24dp 小图（对齐 pixiv 网页），未命中保持原文本。 */
@Composable
private fun CommentText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val contentDescription = stringResource(Res.string.comment_emoji_cd)
    val (annotated, inlineContent) = remember(text, contentDescription) {
        buildEmojiAnnotatedString(text, contentDescription)
    }
    Text(
        text = annotated,
        inlineContent = inlineContent,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier,
    )
}

/** 评论时间为 ISO 格式，取日期部分 yyyy-MM-dd。 */
private fun formatCommentDate(date: String?): String = date?.take(10) ?: ""

@Composable
private fun CommentSkeleton(modifier: Modifier = Modifier) {
    val color = skeletonPulseColor(label = "commentSkeleton")
    LazyColumn(modifier = modifier.fillMaxSize()) {
        items(count = 8) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
                verticalAlignment = Alignment.Top,
            ) {
                SkeletonBlock(Modifier.size(Sizes.s36).clip(CircleShape), color)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.smPlus),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SkeletonBlock(
                            modifier = Modifier.fillMaxWidth(0.4f).height(14.dp).clip(AppShapes.tiny),
                            color = color,
                        )
                        Spacer(Modifier.weight(1f))
                        SkeletonBlock(
                            modifier = Modifier.width(48.dp).height(10.dp).clip(AppShapes.tiny),
                            color = color,
                        )
                    }
                    SkeletonBlock(
                        modifier = Modifier.padding(top = Spacing.sm).fillMaxWidth(0.9f).height(12.dp).clip(AppShapes.tiny),
                        color = color,
                    )
                    SkeletonBlock(
                        modifier = Modifier.padding(top = Spacing.xsPlus).fillMaxWidth(0.65f).height(12.dp).clip(AppShapes.tiny),
                        color = color,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}
