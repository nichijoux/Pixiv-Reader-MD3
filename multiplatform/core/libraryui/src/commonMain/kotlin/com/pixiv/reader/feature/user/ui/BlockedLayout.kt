package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BlockedLayout(
    mutedUsers: List<AuthorInfo?>,
    mutedTags: List<String>,
    localTags: List<String>,
    localBlockedWorks: Set<String>,
    localBlockedUsers: Map<Long, String>,
    filterSpamComments: Boolean,
    commentFilterRules: List<String>,
    isLoading: Boolean,
    serverError: Boolean,
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onRemoveTag: (String) -> Unit,
    onRemoveWork: (String) -> Unit,
    onRemoveUser: (Long) -> Unit,
    onSetSpamFilter: (Boolean) -> Unit,
    onRemoveRule: (String) -> Unit,
    onRetry: () -> Unit,
    onClearTags: () -> Unit,
    onAddTag: (String) -> Unit,
    onAddRule: (String) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val serverTags = remember(mutedTags) {
        mutedTags.map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }
    }
    val serverUsers = remember(mutedUsers) {
        val ids = mutableSetOf<Long>()
        mutedUsers.filter { it == null || it.id <= 0L || ids.add(it.id) }
    }
    var showAddTagDialog by rememberSaveable { mutableStateOf(false) }
    var showClearTagsConfirm by rememberSaveable { mutableStateOf(false) }
    var showAddCommentRuleDialog by rememberSaveable { mutableStateOf(false) }

    val haptic = rememberHapticCue()

    Scaffold(
        topBar = {
            BackTopAppBar(title = stringResource(Res.string.blocked_title), onBack = onBack)
        },
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.md,
                    end = Spacing.lg,
                    bottom = Spacing.xl + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                ),
            ) {
                // ── 本地过滤标签 ──
                item(key = "local_card") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SectionTitle(
                            text = stringResource(Res.string.blocked_local_tags_title),
                            icon = Icons.Filled.Tag,
                            accent = SettingAccentTeal,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            if (localTags.isNotEmpty()) {
                                val clearInteraction = remember { MutableInteractionSource() }
                                TextButton(
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        showClearTagsConfirm = true
                                    },
                                    interactionSource = clearInteraction,
                                    shape = AppShapes.pill,
                                    contentPadding = PaddingValues(horizontal = Spacing.smPlus, vertical = Spacing.xs),
                                    modifier = Modifier
                                        .padding(bottom = Spacing.xsPlus)
                                        .pressScale(clearInteraction),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.blocked_clear),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            AddTagPillButton(onClick = { showAddTagDialog = true })
                        }
                    }
                    MeGroupCard {
                        BlockedSectionBody(
                            descRes = Res.string.blocked_local_tags_desc,
                            isEmpty = localTags.isEmpty(),
                            emptyRes = Res.string.blocked_local_tags_empty,
                        ) {
                            BlockedTagFlowRow {
                                localTags.forEach { tag ->
                                    TagPill(text = tag, onRemove = { onRemoveTag(tag) })
                                }
                            }
                        }
                    }
                }

                // ── 本地屏蔽作品 ──
                item(key = "local_works_card") {
                    SectionSpacer()
                    SectionTitle(
                        text = stringResource(Res.string.blocked_local_works_title),
                        icon = Icons.Filled.Block,
                        accent = SettingAccentOrange,
                    )
                    MeGroupCard {
                        BlockedSectionBody(
                            descRes = Res.string.blocked_local_works_desc,
                            isEmpty = localBlockedWorks.isEmpty(),
                            emptyRes = Res.string.blocked_local_works_empty,
                            contentTopSpace = Spacing.smPlus,
                        ) {
                            val sortedWorks = remember(localBlockedWorks) { localBlockedWorks.sorted() }
                            val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                            val badgeAlpha = if (dark) 0.18f else 0.12f
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                // 键格式 "illust:123" / "novel:456"
                                sortedWorks.forEach { key ->
                                    val parts = key.split(':')
                                    val type = parts.getOrNull(0).orEmpty()
                                    val idStr = parts.getOrNull(1).orEmpty()
                                    val numericId = idStr.toLongOrNull()
                                    val typeLabel = when (type) {
                                        "illust" -> stringResource(Res.string.card_target_illust)
                                        "novel" -> stringResource(Res.string.card_target_novel)
                                        else -> type
                                    }
                                    val typeAccent = resolveAccent(if (type == "novel") SettingAccentTeal else SettingAccentBlue)
                                    val canOpen = numericId != null && numericId > 0L && parts.size == 2 &&
                                        (type == "illust" || type == "novel")
                                    val rowInteraction = remember { MutableInteractionSource() }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (canOpen) Modifier.pressScale(rowInteraction) else Modifier)
                                            .clip(AppShapes.card)
                                            .then(
                                                if (canOpen) {
                                                    Modifier.clickable(
                                                        interactionSource = rowInteraction,
                                                        indication = LocalIndication.current,
                                                    ) {
                                                        haptic(PixivHaptics.HapticCue.SELECT)
                                                        if (type == "novel") onOpenNovel(numericId) else onOpenIllust(numericId)
                                                    }
                                                } else {
                                                    Modifier
                                                },
                                            )
                                            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = typeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = typeAccent,
                                            modifier = Modifier
                                                .clip(AppShapes.pill)
                                                .background(typeAccent.copy(alpha = badgeAlpha))
                                                .padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
                                        )
                                        Text(
                                            text = "#$idStr",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier
                                                .padding(start = Spacing.md)
                                                .weight(1f),
                                        )
                                        UnblockTextButton(onClick = { onRemoveWork(key) })
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 本地屏蔽画师 ──
                item(key = "local_users_card") {
                    SectionSpacer()
                    SectionTitle(
                        text = stringResource(Res.string.blocked_local_users_title),
                        icon = Icons.Filled.PersonOff,
                        accent = SettingAccentBlue,
                    )
                    MeGroupCard {
                        BlockedSectionBody(
                            descRes = Res.string.blocked_local_users_desc,
                            isEmpty = localBlockedUsers.isEmpty(),
                            emptyRes = Res.string.blocked_local_users_empty,
                            contentTopSpace = Spacing.smPlus,
                        ) {
                            val sortedUsers = remember(localBlockedUsers) {
                                localBlockedUsers.entries.sortedBy { it.key }
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                sortedUsers.forEach { (uid, name) ->
                                    val rowInteraction = remember { MutableInteractionSource() }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (uid > 0L) Modifier.pressScale(rowInteraction) else Modifier)
                                            .clip(AppShapes.card)
                                            .clickable(
                                                interactionSource = rowInteraction,
                                                indication = LocalIndication.current,
                                                enabled = uid > 0L,
                                            ) {
                                                haptic(PixivHaptics.HapticCue.SELECT)
                                                onOpenUser(uid)
                                            }
                                            .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        UserAvatar(
                                            name = name.ifBlank { "ID" },
                                            avatarUrl = null,
                                            modifier = Modifier.size(Sizes.s36),
                                        )
                                        Column(
                                            modifier = Modifier
                                                .padding(start = Spacing.md)
                                                .weight(1f),
                                        ) {
                                            Text(
                                                text = name.ifBlank { "ID $uid" },
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            if (name.isNotBlank()) {
                                                Text(
                                                    text = "ID $uid",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        UnblockTextButton(onClick = { onRemoveUser(uid) })
                                    }
                                }
                            }
                        }
                    }
                }

                // ── 评论过滤 ──
                item(key = "comment_filter_card") {
                    SectionSpacer()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        SectionTitle(
                            text = stringResource(Res.string.blocked_comment_filter_title),
                            icon = Icons.AutoMirrored.Filled.Comment,
                            accent = SettingAccentTeal,
                        )
                        AddTagPillButton(onClick = { showAddCommentRuleDialog = true })
                    }
                    MeGroupCard {
                        MeSwitchRow(
                            icon = Icons.Filled.FilterAlt,
                            title = stringResource(Res.string.blocked_comment_spam_switch),
                            subtitle = stringResource(Res.string.blocked_comment_spam_desc),
                            checked = filterSpamComments,
                            accent = SettingAccentTeal,
                            onCheckedChange = onSetSpamFilter,
                        )
                        BlockedSectionBody(
                            descRes = Res.string.blocked_comment_rules_desc,
                            isEmpty = commentFilterRules.isEmpty(),
                            emptyRes = Res.string.blocked_comment_rules_empty,
                            topPadding = Spacing.xs,
                        ) {
                            BlockedTagFlowRow {
                                commentFilterRules.forEach { rule ->
                                    TagPill(
                                        text = rule,
                                        prefix = "",
                                        onRemove = { onRemoveRule(rule) },
                                    )
                                }
                            }
                        }
                    }
                }

                // ── 服务端屏蔽 ──
                item(key = "server_card") {
                    SectionSpacer()
                    SectionTitle(
                        text = stringResource(Res.string.blocked_server_title),
                        icon = Icons.Filled.Shield,
                        accent = SettingAccentViolet,
                    )
                    MeGroupCard {
                        when {
                            isLoading && serverTags.isEmpty() && serverUsers.isEmpty() -> {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = Spacing.xl),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    LoadingIndicator()
                                }
                            }
                            serverError && serverTags.isEmpty() && serverUsers.isEmpty() -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(Spacing.lg),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.blocked_server_load_failed_inline),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = onRetry, shape = AppShapes.pill) {
                                        Text(stringResource(Res.string.retry))
                                    }
                                }
                            }
                            else -> BlockedSectionBody(
                                descRes = Res.string.blocked_server_desc,
                                isEmpty = serverTags.isEmpty() && serverUsers.isEmpty(),
                                emptyRes = Res.string.blocked_server_empty,
                                contentTopSpace = null,
                            ) {
                                if (serverTags.isNotEmpty()) {
                                    Spacer(Modifier.height(Spacing.md))
                                    BlockedTagFlowRow {
                                        serverTags.forEach { tag ->
                                            TagPill(
                                                text = tag,
                                                onRemove = null,
                                            )
                                        }
                                    }
                                }
                                if (serverUsers.isNotEmpty()) {
                                    Spacer(Modifier.height(Spacing.md))
                                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                        serverUsers.forEach { u ->
                                            val canOpen = (u?.id ?: 0L) > 0L
                                            val rowInteraction = remember { MutableInteractionSource() }
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .then(if (canOpen) Modifier.pressScale(rowInteraction) else Modifier)
                                                    .clip(AppShapes.card)
                                                    .clickable(
                                                        interactionSource = rowInteraction,
                                                        indication = LocalIndication.current,
                                                        enabled = canOpen,
                                                    ) {
                                                        haptic(PixivHaptics.HapticCue.SELECT)
                                                        u?.id?.let(onOpenUser)
                                                    }
                                                    .padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                UserAvatar(
                                                    name = u?.name,
                                                    avatarUrl = u?.avatar,
                                                    modifier = Modifier.size(Sizes.s36),
                                                )
                                                Text(
                                                    text = u?.name.orEmpty(),
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier
                                                        .padding(start = Spacing.md)
                                                        .weight(1f),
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
    }

    if (showClearTagsConfirm) {
        ConfirmDialog(
            title = stringResource(Res.string.blocked_clear_tags_confirm_title),
            message = stringResource(Res.string.blocked_clear_tags_confirm_message),
            confirmText = stringResource(Res.string.blocked_clear),
            variant = ConfirmDialogVariant.DANGER,
            onConfirm = {
                showClearTagsConfirm = false
                onClearTags()
            },
            onDismiss = { showClearTagsConfirm = false },
        )
    }

    if (showAddTagDialog) {
        BlockedInputDialog(
            titleRes = Res.string.blocked_add_tag_title,
            placeholderRes = Res.string.blocked_local_tags_input_hint,
            icon = Icons.Filled.Tag,
            showClearButton = true,
            onAdd = { tag ->
                onAddTag(tag)
                showAddTagDialog = false
            },
            onDismiss = { showAddTagDialog = false },
        )
    }

    if (showAddCommentRuleDialog) {
        BlockedInputDialog(
            titleRes = Res.string.blocked_comment_add_rule_title,
            placeholderRes = Res.string.blocked_comment_rule_hint,
            icon = Icons.Filled.FilterAlt,
            showClearButton = false,
            onAdd = { rule ->
                onAddRule(rule)
                showAddCommentRuleDialog = false
            },
            onDismiss = { showAddCommentRuleDialog = false },
        )
    }
}

@Composable
private fun BlockedSectionBody(
    descRes: UiStringId,
    isEmpty: Boolean,
    emptyRes: UiStringId,
    contentTopSpace: Dp? = Spacing.md,
    topPadding: Dp = Spacing.lg,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec())
            .padding(start = Spacing.lg, end = Spacing.lg, top = topPadding, bottom = Spacing.lg),
    ) {
        if (isEmpty) {
            Text(
                text = stringResource(emptyRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text(
                text = stringResource(descRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (contentTopSpace != null) Spacer(Modifier.height(contentTopSpace))
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BlockedTagFlowRow(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        content = content,
    )
}

@Composable
private fun UnblockTextButton(onClick: () -> Unit) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    TextButton(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        interactionSource = interaction,
        shape = AppShapes.pill,
        modifier = Modifier.pressScale(interaction),
    ) {
        Text(
            stringResource(Res.string.blocked_unblock),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun BlockedInputDialog(
    titleRes: UiStringId,
    placeholderRes: UiStringId,
    icon: ImageVector,
    showClearButton: Boolean,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val submit = {
        val cleaned = draft.trim()
        if (cleaned.isNotEmpty()) onAdd(cleaned)
    }
    ConfirmDialog(
        title = stringResource(titleRes),
        confirmText = stringResource(Res.string.blocked_add_tag_action),
        confirmEnabled = draft.isNotBlank(),
        onConfirm = submit,
        onDismiss = onDismiss,
        variant = ConfirmDialogVariant.NEUTRAL,
        icon = icon,
        accent = SettingAccentTeal,
        bodyContent = {
            PixivTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = stringResource(placeholderRes),
                showClear = showClearButton,
                focusRequester = focusRequester,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier.fillMaxWidth(),
            )
            // 等弹窗自己的组合挂载输入框后再请求焦点。
            LaunchedEffect(focusRequester) { focusRequester.requestFocus() }
        },
    )
}

@Composable
private fun AddTagPillButton(onClick: () -> Unit) {
    val accent = resolveAccent(SettingAccentTeal)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberHapticCue()
    Surface(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        interactionSource = interaction,
        shape = AppShapes.pill,
        color = accent.copy(alpha = pillAlpha),
        border = BorderStroke(0.5.dp, accent.copy(alpha = if (dark) 0.4f else 0.28f)),
        modifier = Modifier
            .padding(bottom = Spacing.xsPlus)
            .pressScale(interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
        ) {
            Icon(
                imageVector = Icons.Filled.Add,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(Sizes.s16),
            )
            Text(
                text = stringResource(Res.string.blocked_add_tag_action),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                color = accent,
            )
        }
    }
}

@Composable
private fun TagPill(
    text: String,
    onRemove: (() -> Unit)?,
    prefix: String = "#",
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberHapticCue()
    Row(
        modifier = Modifier
            .then(if (onRemove != null) Modifier.pressScale(interaction) else Modifier)
            .clip(AppShapes.pill)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .then(
                if (onRemove != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = LocalIndication.current,
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onRemove()
                        },
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = Spacing.md, vertical = Spacing.xsPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "$prefix$text",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            Spacer(Modifier.size(Spacing.xs))
            Icon(
                imageVector = Icons.Filled.Close,
                contentDescription = stringResource(Res.string.cd_delete_tag, text),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
