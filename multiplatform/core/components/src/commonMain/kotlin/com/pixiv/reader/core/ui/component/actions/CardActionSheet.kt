package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.shared.Work
import androidx.compose.runtime.key
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.ModalBottomSheet
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.interaction.WorkActions
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

class CardSheetTarget<T>(
    val work: Work,
    val payload: T,
    val isBookmarked: Boolean?,
    val localOnly: Boolean,
) {
    val targetType get() = work.targetType
    val targetId get() = work.id
    val title get() = work.title
    val coverUrl get() = work.cardCover ?: work.cover
    val authorId get() = work.creator.id.takeIf { it > 0 }
    val authorName get() = work.creator.name
    val tags get() = work.cardTags ?: work.tags
}

/** 菜单保留打开时的快照。关闭动画结束时只消费本次目标，异步操作由页面或应用的作用域持有。 */
class CardMenu<T> {
    var selected by mutableStateOf<CardSheetTarget<T>?>(null)
        private set

    fun show(work: Work, payload: T, checked: Boolean?, localOnly: Boolean = false) {
        if ((work.isImage || work.isNovel) && work.id > 0) {
            selected = CardSheetTarget(work, payload, checked, localOnly)
        }
    }

    @Composable
    fun Sheet(
        rules: CardBlockRules,
        notification: NotificationHostState?,
        perform: (suspend () -> Unit) -> Unit,
        changeLater: suspend (CardSheetTarget<T>, Boolean) -> LocalResult?,
        changeFilter: suspend (FilterTarget, Boolean) -> LocalResult?,
        copy: suspend (label: String, text: String) -> Unit,
        share: suspend (String) -> Unit,
        download: (CardSheetTarget<T>) -> Unit,
        edit: (Work, Boolean) -> Unit,
        signedIn: Boolean = true,
        readLaterIds: Set<String>? = null,
        lookupLater: (suspend (Work) -> Boolean)? = null,
        copiedType: NotificationType = NotificationType.Info,
    ) {
        val target = selected ?: return
        val actions = WorkActions.forWork(target.targetType, target.targetId, target.localOnly, signedIn) ?: return
        key(target) {
            CardActionSheet(
                target, actions, rules, bookmarkKnown = target.isBookmarked != null,
                readLater = readLaterIds?.contains(actions.key), notification = notification, perform = perform,
                changeLater = { changeLater(target, it) }, changeFilter = changeFilter,
                copy = copy, share = share, copiedType = copiedType,
                lookupLater = lookupLater?.let { lookup -> { lookup(target.work) } },
                onDownloadIllust = { download(target) },
                onEditBookmark = { target.isBookmarked?.let { edit(target.work, it) } },
                onDismiss = { if (selected === target) selected = null },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CardActionSheet(
    target: CardSheetTarget<*>,
    work: WorkActions,
    rules: CardBlockRules,
    bookmarkKnown: Boolean,
    readLater: Boolean?,
    notification: NotificationHostState?,
    perform: (suspend () -> Unit) -> Unit,
    changeLater: suspend (Boolean) -> LocalResult?,
    changeFilter: suspend (FilterTarget, Boolean) -> LocalResult?,
    copy: suspend (label: String, text: String) -> Unit,
    share: suspend (String) -> Unit,
    onDownloadIllust: () -> Unit,
    onEditBookmark: () -> Unit,
    onDismiss: () -> Unit,
    lookupLater: (suspend () -> Boolean)? = null,
    copiedType: NotificationType = NotificationType.Info,
) {
    val author = target.authorId?.takeIf { it > 0L }
    val isBlocked = rules.blocked(work.key)
    val isAuthorBlocked = author != null && rules.authorBlocked(author)
    val mutedTags = rules.mutedTags
    val canEditBookmark = work.canBookmark && bookmarkKnown
    var restored by remember(work.key) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(work.key, readLater) {
        if (readLater == null && lookupLater != null) restored = optional(lookupLater)
    }
    val inReadLater = readLater ?: restored ?: false
    val undo = stringResource(Res.string.action_undo)
    val blockedText = stringResource(if (isBlocked) Res.string.card_msg_unblocked else Res.string.card_msg_blocked)
    val authorText = stringResource(if (isAuthorBlocked) Res.string.card_msg_author_unblocked else Res.string.card_msg_author_blocked)
    val added = stringResource(Res.string.card_msg_read_later_added)
    val removed = stringResource(Res.string.card_msg_read_later_removed)
    val copiedId = stringResource(Res.string.card_msg_id_copied, target.targetId)
    val copiedLink = stringResource(Res.string.card_msg_link_copied)

    fun notifyChange(message: String, result: LocalResult?) {
        if (result != null) notification?.show(message, NotificationType.Success, undo) { perform(result.undo) }
    }

    fun toggleFilter(filter: FilterTarget, enabled: Boolean, message: String) {
        perform { notifyChange(message, changeFilter(filter, enabled)) }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = rememberCoroutineScope()
    val haptic = rememberHapticCue()
    var isDismissing by remember(target) { mutableStateOf(false) }
    var tagsExpanded by remember(target.targetType, target.targetId) { mutableStateOf(false) }
    val uniqueTags = remember(target.tags) { target.tags.distinct().take(12) }

    fun dismissSheet(afterHide: (() -> Unit)? = null) {
        if (isDismissing) return
        isDismissing = true
        sheetScope.launch {
            var completed = false
            try {
                sheetState.hide()
                completed = true
            } finally {
                onDismiss()
                if (completed) afterHide?.invoke()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { onDismiss() },
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = SheetMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
            ) {
                CardActionPreviewHeader(
                    target = target,
                    inReadLater = inReadLater,
                    isBlocked = isBlocked || isAuthorBlocked,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    QuickUtilityButton(
                        icon = Icons.Filled.ContentCopy,
                        label = stringResource(Res.string.card_action_copy_id),
                        onClick = {
                            if (isDismissing) return@QuickUtilityButton
                            haptic(PixivHaptics.HapticCue.SELECT)
                            perform {
                                copy("pixiv_id", target.targetId.toString())
                                notification?.show(copiedId)
                            }
                            dismissSheet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickUtilityButton(
                        icon = Icons.Filled.Link,
                        label = stringResource(Res.string.card_action_copy_link),
                        onClick = {
                            if (isDismissing) return@QuickUtilityButton
                            haptic(PixivHaptics.HapticCue.SELECT)
                            perform {
                                copy("pixiv_url", work.url)
                                notification?.show(copiedLink, copiedType)
                            }
                            dismissSheet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickUtilityButton(
                        icon = Icons.Filled.Share,
                        label = stringResource(Res.string.card_action_share),
                        onClick = {
                            if (isDismissing) return@QuickUtilityButton
                            haptic(PixivHaptics.HapticCue.SELECT)
                            dismissSheet { perform { share(work.share(target.title)) } }
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (work.canDownload) {
                            CardActionRow(
                                icon = Icons.Filled.Download,
                                title = stringResource(Res.string.card_action_download),
                                accent = SettingAccentGreen,
                                onClick = {
                                    if (isDismissing) return@CardActionRow
                                    onDownloadIllust()
                                    dismissSheet()
                                },
                            )
                        }
                        if (canEditBookmark) {
                            CardActionRow(
                                icon = Icons.AutoMirrored.Filled.Label,
                                title = stringResource(Res.string.bookmark_edit_title),
                                accent = SettingAccentPink,
                                onClick = {
                                    if (isDismissing) return@CardActionRow
                                    dismissSheet(afterHide = onEditBookmark)
                                },
                            )
                        }
                        CardActionRow(
                            icon = if (inReadLater) Icons.Filled.BookmarkRemove else Icons.Filled.Schedule,
                            title = stringResource(
                                if (inReadLater) Res.string.card_action_read_later_remove
                                else Res.string.card_action_read_later,
                            ),
                            accent = if (inReadLater) SettingAccentOrange else SettingAccentBlue,
                            onClick = {
                                if (isDismissing) return@CardActionRow
                                perform {
                                    val previous = readLater ?: restored ?: lookupLater?.invoke() ?: false
                                    notifyChange(if (previous) removed else added, changeLater(!previous))
                                }
                                dismissSheet()
                            },
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CardActionRow(
                            icon = if (isBlocked) Icons.Filled.Visibility else Icons.Filled.Block,
                            title = stringResource(
                                if (isBlocked) Res.string.card_action_unblock else Res.string.card_action_block,
                            ),
                            accent = if (isBlocked) SettingAccentGreen else Color.Unspecified,
                            destructive = !isBlocked,
                            onClick = {
                                if (isDismissing) return@CardActionRow
                                toggleFilter(FilterTarget.Work(work.key), !isBlocked, blockedText)
                                dismissSheet()
                            },
                        )
                        if (author != null) {
                            CardActionRow(
                                icon = if (isAuthorBlocked) Icons.Filled.PersonOutline else Icons.Filled.PersonOff,
                                title = stringResource(
                                    if (isAuthorBlocked) Res.string.card_action_unblock_author
                                    else Res.string.card_action_block_author,
                                ),
                                accent = if (isAuthorBlocked) SettingAccentGreen else Color.Unspecified,
                                destructive = !isAuthorBlocked,
                                onClick = {
                                    if (isDismissing) return@CardActionRow
                                    toggleFilter(FilterTarget.Author(author, target.authorName), !isAuthorBlocked, authorText)
                                    dismissSheet()
                                },
                            )
                        }
                        if (uniqueTags.isNotEmpty()) {
                            val motionScheme = MaterialTheme.motionScheme
                            val mutedCount = remember(uniqueTags, mutedTags) {
                                uniqueTags.count { it.trim().lowercase() in mutedTags }
                            }
                            val badgeText = if (mutedCount > 0) {
                                "$mutedCount/${uniqueTags.size}"
                            } else {
                                "${uniqueTags.size}"
                            }
                            val chevronRotation = animateFloatAsState(
                                targetValue = if (tagsExpanded) 180f else 0f,
                                animationSpec = motionScheme.fastEffectsSpec(),
                                label = "tagsChevronRotation",
                            )
                            // 默认折叠：避免首帧一次组合测量多枚 FilterChip 并压低弹层初始高度
                            CardActionRow(
                                icon = Icons.Filled.Tag,
                                title = stringResource(Res.string.card_action_mute_tags),
                                accent = SettingAccentTeal,
                                trailingText = badgeText,
                                trailingIcon = Icons.Filled.ExpandMore,
                                trailingIconRotation = chevronRotation::value,
                                onClick = { tagsExpanded = !tagsExpanded },
                            )
                            AnimatedVisibility(
                                visible = tagsExpanded,
                                enter = expandVertically(motionScheme.fastSpatialSpec()) +
                                    fadeIn(motionScheme.fastEffectsSpec()),
                                exit = shrinkVertically(motionScheme.fastSpatialSpec()) +
                                    fadeOut(motionScheme.fastEffectsSpec()),
                            ) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = Spacing.mdPlus, end = Spacing.mdPlus, bottom = Spacing.md),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
                                ) {
                                    uniqueTags.forEach { tag ->
                                        val isMuted = tag.trim().lowercase() in mutedTags
                                        val message = stringResource(
                                            if (isMuted) Res.string.card_msg_tag_unmuted else Res.string.card_msg_tag_muted, tag,
                                        )
                                        FilterChip(
                                            selected = isMuted,
                                            onClick = {
                                                haptic(PixivHaptics.HapticCue.TOGGLE)
                                                toggleFilter(FilterTarget.Tag(tag), !isMuted, message)
                                            },
                                            label = {
                                                Text(
                                                    text = "#$tag",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickUtilityButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = AppShapes.large,
        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.sm),
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(Sizes.s16),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

@Composable
private fun CardActionPreviewHeader(
    target: CardSheetTarget<*>,
    inReadLater: Boolean,
    isBlocked: Boolean,
) {
    val isNovel = target.targetType == "novel"
    val typeAccent = resolveAccent(if (isNovel) SettingAccentTeal else SettingAccentBlue)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f
    val displayTitle = target.title.takeIf { it.isNotBlank() } ?: "#${target.targetId}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.smPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            val thumbModifier = if (isNovel) {
                Modifier
                    .size(width = NovelThumbWidth, height = NovelThumbHeight)
                    .clip(AppShapes.small)
            } else {
                Modifier
                    .size(Sizes.s44)
                    .clip(AppShapes.cardSmall)
            }
            Box(
                modifier = thumbModifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                val contentModifier = Modifier
                    .fillMaxSize()
                    .then(if (isBlocked) Modifier.blur(10.dp) else Modifier)
                when {
                    !target.coverUrl.isNullOrBlank() -> PixivImage(
                        url = target.coverUrl,
                        contentDescription = displayTitle,
                        modifier = contentModifier,
                    )

                    isNovel -> SeriesBookCover(
                        modifier = contentModifier,
                        iconSize = Sizes.s22,
                        shape = AppShapes.small,
                    )

                    else -> AccentIconBadge(
                        icon = Icons.Filled.Image,
                        accent = SettingAccentBlue,
                        size = Sizes.s44,
                        cornerRadius = 10.dp,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusChip(
                        text = stringResource(if (isNovel) Res.string.card_target_novel else Res.string.card_target_illust),
                        containerColor = typeAccent.copy(alpha = pillAlpha),
                        contentColor = typeAccent,
                    )
                    if (inReadLater) {
                        val readLaterAccent = resolveAccent(SettingAccentAmber)
                        StatusChip(
                            text = stringResource(Res.string.card_action_read_later),
                            containerColor = readLaterAccent.copy(alpha = pillAlpha),
                            contentColor = readLaterAccent,
                        )
                    }
                    if (isBlocked) {
                        StatusChip(
                            text = stringResource(Res.string.card_blocked_badge),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val author = target.authorName.takeIf { it.isNotBlank() }
                if (author != null) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = contentColor,
        modifier = Modifier
            .clip(AppShapes.pill)
            .background(containerColor)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
    )
}

@Composable
private fun CardActionRow(
    icon: ImageVector,
    title: String,
    accent: Color,
    destructive: Boolean = false,
    trailingText: String? = null,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    trailingIconRotation: (() -> Float)? = null,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val errorAlpha = if (dark) 0.18f else 0.12f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .pressScale(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onClick()
                },
            )
            .padding(horizontal = Spacing.mdPlus, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (destructive) {
            val errorColor = MaterialTheme.colorScheme.error
            Box(
                modifier = Modifier
                    .size(Sizes.s36)
                    .background(errorColor.copy(alpha = errorAlpha), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = errorColor,
                    modifier = Modifier.size(Sizes.s18),
                )
            }
        } else {
            AccentIconBadge(
                icon = icon,
                accent = accent,
                size = Sizes.s36,
                cornerRadius = 10.dp,
                iconSize = Sizes.s18,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.md, end = Spacing.sm),
        )
        if (!trailingText.isNullOrEmpty()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = Spacing.xs),
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (trailingIconRotation != null) {
                Modifier.graphicsLayer { rotationZ = trailingIconRotation() }
            } else {
                Modifier
            },
        )
    }
}

private val SheetTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetMaxWidth = 560.dp
private val NovelThumbWidth = 38.dp
private val NovelThumbHeight = 50.dp
