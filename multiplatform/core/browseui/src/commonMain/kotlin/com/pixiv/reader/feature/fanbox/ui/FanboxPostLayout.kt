package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.ModeComment
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.fanbox.FANBOX_WEB_URL
import com.pixiv.reader.core.network.fanbox.FanboxCommentPreview
import com.pixiv.reader.core.network.fanbox.FanboxPostPreview
import com.pixiv.reader.core.network.fanbox.FanboxSection
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.feature.fanbox.state.FanboxContent
import com.pixiv.reader.feature.fanbox.state.FanboxPostController
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.floatingDetailActionsEnabled
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.fanbox.state.FanboxCommentsState
import com.pixiv.reader.feature.fanbox.state.FanboxPlansState
import com.pixiv.reader.feature.fanbox.state.FanboxPostState
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource
import kotlinx.coroutines.launch

@Composable
fun FanboxArticlePage(
    id: String,
    controller: FanboxPostController,
    onBack: (() -> Unit)?,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (FanboxPostPreview, String, String) -> Unit,
    onExternal: (String) -> Unit,
    formatBytes: (Long) -> String,
) {
    val state by controller.state.collectAsState()
    key(id) {
        FanboxPostLayout(
            id, state, controller, onBack, onOpenWeb,
            onOpenImage = { url, name ->
                val current = controller.state.value
                if (current.id == id) current.post.postOrNull?.let { onOpenImage(it, url, name) }
            },
            openLink = { url, title -> openFanboxLink(url, title, onOpenWeb, onExternal) },
            formatBytes = formatBytes,
        )
    }
}

@Composable
fun FanboxPostLayout(
    id: String,
    state: FanboxContent,
    controller: FanboxPostController,
    onBack: (() -> Unit)?,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    openLink: (String, String) -> Unit,
    formatBytes: (Long) -> String,
) {
    val shown = if (state.id == id) state else FanboxContent()
    val post = shown.post.postOrNull
    val title = post?.title.orEmpty().ifBlank { stringResource(Res.string.fanbox_post_title) }
    val postUrl = "${FANBOX_WEB_URL}posts/$id"
    val content: @Composable (Modifier) -> Unit = { modifier ->
        FanboxPostContent(
            postState = shown.post, plansState = shown.plans, commentsState = shown.comments,
            postUrl = postUrl, onRetry = controller::retry, onRetryPlans = controller::retryPlans,
            onRetryComments = controller::retryComments, onOpenWeb = onOpenWeb,
            onOpenImage = onOpenImage, openLink = { openLink(it, title) },
            formatBytes = formatBytes, modifier = modifier,
        )
    }
    if (onBack == null) {
        content(Modifier)
        return
    }
    Scaffold(
        topBar = {
            BackTopAppBar(
                title = title,
                onBack = onBack,
                singleLineOverflow = TextOverflow.Ellipsis,
                actions = {
                    if (post == null || !floatingDetailActionsEnabled) {
                        IconButton(onClick = { onOpenWeb(postUrl, title) }) {
                            Icon(
                                Icons.Filled.OpenInBrowser,
                                contentDescription = stringResource(Res.string.fanbox_open_in_web),
                            )
                        }
                    }
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        content(Modifier.padding(padding))
    }
}

/** 全屏路由与平板详情 pane 共用的内容块。 */
@Composable
private fun FanboxPostContent(
    postState: FanboxPostState,
    plansState: FanboxPlansState,
    commentsState: FanboxCommentsState,
    postUrl: String,
    onRetry: () -> Unit,
    onRetryPlans: () -> Unit,
    onRetryComments: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    openLink: (String) -> Unit,
    formatBytes: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val fallbackTitle = stringResource(Res.string.fanbox_post_title)
    AdaptiveContentBox(modifier = modifier) {
        when (postState) {
            FanboxPostState.Loading -> LoadingBox()
            FanboxPostState.Filtered -> EmptyBox(stringResource(Res.string.content_filtered_empty))
            FanboxPostState.LoginRequired -> SessionExpiredBox(
                onLoginAgain = { onOpenWeb("${FANBOX_WEB_URL}login", "FANBOX") }, onRetry = onRetry,
            )
            is FanboxPostState.Error -> ErrorBox(message = postState.message, onRetry = onRetry)
            is FanboxPostState.Loaded -> key(postUrl) {
                val post = postState.post
                val postTitle = post.title.orEmpty().ifEmpty { fallbackTitle }
                val openPost = { onOpenWeb(postUrl, postTitle) }
                val openAuthor: (() -> Unit)? = post.creatorId?.takeIf { it.isNotBlank() }?.let { id ->
                    { onOpenWeb("${FANBOX_WEB_URL}@$id", post.user?.name.orEmpty()) }
                }
                val listState = rememberLazyListState()
                val scope = rememberCoroutineScope()
                val actions = buildList {
                    if (openAuthor != null) {
                        add(
                            DetailBottomAction(
                                icon = Icons.Filled.Person,
                                label = stringResource(Res.string.reverse_search_open_author),
                                accent = SettingAccentBlue,
                                onClick = openAuthor,
                            ),
                        )
                    }
                    add(
                        DetailBottomAction(
                            icon = Icons.Filled.ModeComment,
                            label = stringResource(Res.string.detail_comments),
                            accent = SettingAccentTeal,
                            onClick = {
                                // 评论区始终是最后一项，正文分段和赞助方案数量可变。
                                val target = listState.layoutInfo.totalItemsCount - 1
                                if (target >= 0) scope.launch { listState.animateScrollToItem(target) }
                            },
                        ),
                    )
                    add(
                        DetailBottomAction(
                            icon = Icons.Filled.OpenInBrowser,
                            label = stringResource(Res.string.fanbox_open_in_web),
                            accent = SettingAccentViolet,
                            onClick = openPost,
                        ),
                    )
                }
                DetailActionOverlay(actions) { bottom ->
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            bottom = Spacing.xl + bottom + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                        ),
                    ) {
                        item(key = "header") { PostHeader(post, openAuthor) }
                        item(key = "body_notice") {
                            BodyNotice(
                                postState = postState,
                                onOpenWeb = openPost,
                            )
                        }

                        postState.sections.takeUnless { post.isRestricted }.orEmpty().forEachIndexed { index, section ->
                            item(key = "section_$index") {
                                SectionContent(
                                    section = section, formatBytes = formatBytes,
                                    onOpenImage = onOpenImage,
                                    openLink = openLink,
                                    onOpenPostWeb = openPost,
                                )
                            }
                        }

                        if (post.isRestricted && !post.creatorId.isNullOrBlank()) {
                            item(key = "plans") {
                                PlansSection(
                                    state = plansState,
                                    plansUrl = "${FANBOX_WEB_URL}@${post.creatorId.orEmpty()}/plans",
                                    creatorName = post.user?.name.orEmpty(),
                                    onRetry = onRetryPlans,
                                    onOpenWeb = onOpenWeb,
                                )
                            }
                        }
                        item(key = "comments") {
                            CommentsSection(
                                state = if (post.isRestricted) FanboxCommentsState.Locked else commentsState,
                                onRetry = onRetryComments,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostHeader(post: FanboxPostPreview, openAuthor: (() -> Unit)?) {
    val fallbackTitle = stringResource(Res.string.fanbox_post_title)
    Column(modifier = Modifier.fillMaxWidth()) {
        if (post.coverUrl.isNotEmpty()) {
            PixivImage(
                url = post.coverUrl,
                contentDescription = post.title,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
        }
        Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)) {
            Text(
                text = post.title.orEmpty().ifEmpty { fallbackTitle },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            if (post.feeRequired > 0) {
                Text(
                    text = stringResource(Res.string.fanbox_fee_required, post.feeRequired),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = Spacing.xs),
                )
            }
            val haptic = rememberHapticCue()
            val canOpenAuthor = openAuthor != null
            val authorInteraction = remember { MutableInteractionSource() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (canOpenAuthor) Modifier.pressScale(authorInteraction) else Modifier)
                    .clip(AppShapes.card)
                    .clickable(
                        interactionSource = authorInteraction,
                        indication = LocalIndication.current,
                        enabled = canOpenAuthor,
                    ) {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        openAuthor?.invoke()
                    }
                    .padding(vertical = Spacing.sm),
            ) {
                UserAvatar(
                    name = post.user?.name,
                    avatarUrl = post.user?.iconUrl,
                    modifier = Modifier.size(Sizes.s28),
                )
                Text(
                    text = post.user?.name.orEmpty(),
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = Spacing.sm).weight(1f),
                )
                Text(
                    text = formatFanboxDate(post.publishedDatetime),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (canOpenAuthor) {
                    Icon(
                        imageVector = Icons.Filled.ChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.xxs).size(Sizes.s18),
                    )
                }
            }
        }
    }
}

/** 受限帖说明与正文降级说明共用；正文降级提供直达网页按钮。 */
@Composable
private fun BodyNotice(
    postState: FanboxPostState.Loaded,
    onOpenWeb: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val restricted = postState.post.isRestricted
    if (restricted || postState.bodyFallback) {
        Surface(
            shape = AppShapes.card,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            ) {
                Icon(
                    imageVector = if (restricted) Icons.Filled.Lock else Icons.Filled.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Sizes.s18),
                )
                Text(
                    text = stringResource(if (restricted) Res.string.fanbox_restricted_title else Res.string.fanbox_body_fallback),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = Spacing.sm)
                        .weight(1f),
                )
                if (!floatingDetailActionsEnabled) {
                    TextButton(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onOpenWeb()
                        },
                        shape = AppShapes.pill,
                    ) {
                        Text(stringResource(Res.string.fanbox_open_in_web))
                    }
                }
            }
        }
    }
}

@Composable
private fun LockNoticeRow(message: String, modifier: Modifier = Modifier) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    ) {
        Icon(
            imageVector = Icons.Filled.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Sizes.s18),
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

@Composable
private fun SectionContent(
    section: FanboxSection,
    formatBytes: (Long) -> String,
    onOpenImage: (String, String) -> Unit,
    openLink: (String) -> Unit,
    onOpenPostWeb: () -> Unit,
) {
    when (section) {
        is FanboxSection.Paragraph -> ParagraphText(section, openLink = openLink)
        is FanboxSection.Header -> Text(
            text = section.text,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        )
        is FanboxSection.Image -> BodyImage(section, onOpenImage = onOpenImage)
        is FanboxSection.File -> FileCard(section, formatBytes, onOpenWeb = onOpenPostWeb)
        is FanboxSection.Embed -> EmbedCard(section, openLink = openLink)
    }
}

/** fanbox.cc 链接进 WebView，站外走系统浏览器；加粗区间内联渲染。 */
@Composable
private fun ParagraphText(section: FanboxSection.Paragraph, openLink: (String) -> Unit) {
    val linkColor = MaterialTheme.colorScheme.primary
    val maxLen = section.text.length
    val annotated = buildAnnotatedString {
        append(section.text)
        section.boldSpans.forEach { span ->
            // 服务端风格偏移按字符索引下发，钳制到文本边界防止越界崩溃。
            val start = span.offset.coerceIn(0, maxLen)
            val end = (span.offset + span.length).coerceIn(start, maxLen)
            if (end > start) {
                addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, end)
            }
        }
        section.links.forEach { link ->
            val url = link.url ?: return@forEach
            val start = link.offset.coerceIn(0, maxLen)
            val end = (link.offset + link.length).coerceIn(start, maxLen)
            if (end > start) {
                addLink(
                    androidx.compose.ui.text.LinkAnnotation.Url(
                        url = url,
                        styles = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)),
                        linkInteractionListener = { openLink(url) },
                    ),
                    start,
                    end,
                )
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xsPlus),
    )
}

/** 正文图片：有宽高按原比例，否则 16:9 占位；点击进全屏预览。 */
@Composable
private fun BodyImage(section: FanboxSection.Image, onOpenImage: (String, String) -> Unit) {
    val url = section.url ?: section.thumbnailUrl
    if (url.isNullOrBlank()) return
    val ratio = if (section.width > 0 && section.height > 0) {
        section.width.toFloat() / section.height.toFloat()
    } else {
        16f / 9f
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs)
            .clickable { onOpenImage(url, url.substringBefore('?').substringBefore('#').substringAfterLast('/')) },
    ) {
        PixivImage(
            url = url,
            contentDescription = stringResource(Res.string.fanbox_view_image),
            modifier = Modifier.fillMaxWidth().aspectRatio(ratio),
        )
    }
}

/** 附件卡（点击进网页下载）与嵌入占位卡（服务商标签 + 跳转）共用行卡。 */
@Composable
private fun AttachmentRowCard(
    icon: ImageVector,
    title: String,
    badgeText: String,
    badgeColor: Color,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Card(
        shape = AppShapes.card,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .then(if (onClick != null) Modifier.pressScale(interaction) else Modifier),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                        ) {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onClick()
                        }
                    } else {
                        Modifier
                    },
                )
                .padding(Spacing.md),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.s20),
            )
            Column(modifier = Modifier.padding(start = Spacing.sm).weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrEmpty()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor,
            )
        }
    }
}

@Composable
private fun FileCard(section: FanboxSection.File, formatBytes: (Long) -> String, onOpenWeb: () -> Unit) = AttachmentRowCard(
    icon = Icons.AutoMirrored.Filled.InsertDriveFile,
    title = section.name.orEmpty(),
    subtitle = if (section.size > 0) formatBytes(section.size) else null,
    badgeText = stringResource(Res.string.fanbox_file_badge),
    badgeColor = MaterialTheme.colorScheme.primary,
    onClick = onOpenWeb,
)

@Composable
private fun EmbedCard(section: FanboxSection.Embed, openLink: (String) -> Unit) {
    val url = section.url
    AttachmentRowCard(
        icon = Icons.Filled.OpenInBrowser,
        title = section.label ?: stringResource(Res.string.fanbox_embed_open),
        badgeText = stringResource(Res.string.fanbox_embed_open),
        badgeColor = MaterialTheme.colorScheme.primary,
        onClick = if (!url.isNullOrBlank()) ({ openLink(url) }) else null,
    )
}

@Composable
private fun FanboxSectionColumn(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(top = Spacing.lg)) {
        SectionTitle(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = Spacing.lg),
        )
        content()
    }
}

@Composable
private fun SectionLoadingBox() {
    Box(Modifier.fillMaxWidth().height(96.dp)) { LoadingBox(Modifier.fillMaxSize()) }
}

@Composable
private fun SectionErrorRow(message: String?, onRetry: () -> Unit) {
    val haptic = rememberHapticCue()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg),
    ) {
        Text(
            text = message?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.load_failed),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        TextButton(
            onClick = {
                haptic(PixivHaptics.HapticCue.SELECT)
                onRetry()
            },
            shape = AppShapes.pill,
        ) {
            Text(stringResource(Res.string.fanbox_retry))
        }
    }
}

/** 赞助方案段（受限帖）：标题 + 方案卡（费用 / 说明 / 加入按钮 → 网页）。 */
@Composable
private fun PlansSection(
    state: FanboxPlansState,
    plansUrl: String,
    creatorName: String,
    onRetry: () -> Unit,
    onOpenWeb: (String, String) -> Unit,
) = FanboxSectionColumn(title = stringResource(Res.string.fanbox_plans_title)) {
    val haptic = rememberHapticCue()
    when (state) {
        FanboxPlansState.Idle -> Unit
        FanboxPlansState.Loading -> SectionLoadingBox()
        is FanboxPlansState.Error -> SectionErrorRow(state.message, onRetry = onRetry)
        is FanboxPlansState.Loaded -> state.items.forEach { plan ->
            val joinInteraction = remember { MutableInteractionSource() }
            Card(
                shape = AppShapes.card,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            ) {
                Column(modifier = Modifier.padding(Spacing.md)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = plan.title.orEmpty(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = stringResource(Res.string.fanbox_plan_fee, plan.fee),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    // description 跨模块属性，先落局部变量再判空（isNullOrBlank 后无法智能转换）
                    val planDescription = plan.description
                    if (!planDescription.isNullOrBlank()) {
                        Text(
                            text = planDescription,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = Spacing.xs),
                        )
                    }
                    Button(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onOpenWeb(plansUrl, creatorName)
                        },
                        interactionSource = joinInteraction,
                        shape = AppShapes.pill,
                        modifier = Modifier
                            .padding(top = Spacing.sm)
                            .align(Alignment.End)
                            .pressScale(joinInteraction),
                    ) {
                        Text(stringResource(Res.string.fanbox_plan_join))
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentsSection(
    state: FanboxCommentsState,
    onRetry: () -> Unit,
) {
    val commentCount = (state as? FanboxCommentsState.Loaded)
        ?.items?.sumOf { 1 + it.replies.size } ?: 0
    FanboxSectionColumn(title = stringResource(Res.string.fanbox_comments_title, commentCount)) {
        when (state) {
            FanboxCommentsState.Locked -> LockNoticeRow(stringResource(Res.string.fanbox_comments_locked))
            FanboxCommentsState.Loading -> SectionLoadingBox()
            is FanboxCommentsState.Error -> SectionErrorRow(state.message, onRetry = onRetry)
            is FanboxCommentsState.Loaded -> if (state.items.isEmpty()) {
                Text(
                    text = stringResource(Res.string.fanbox_comments_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg),
                )
            } else {
                state.items.forEach { comment ->
                    CommentRow(comment = comment, indent = false)
                    comment.replies.forEach { reply ->
                        CommentRow(comment = reply, indent = true)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(comment: FanboxCommentPreview, indent: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = if (indent) Spacing.xl else Spacing.lg,
                end = Spacing.lg,
                top = Spacing.xs,
                bottom = Spacing.xs,
            ),
    ) {
        UserAvatar(
            name = comment.user?.name,
            avatarUrl = comment.user?.iconUrl,
            modifier = Modifier.size(if (indent) Sizes.s20 else Sizes.s28),
        )
        Column(modifier = Modifier.padding(start = Spacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.user?.name.orEmpty(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Text(
                    text = formatFanboxDate(comment.createdDatetime),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = Spacing.sm),
                )
            }
            Text(
                text = comment.body.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = Spacing.xxs),
            )
        }
    }
}
