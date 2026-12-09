package com.pixiv.reader.feature.user.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.FilterAlt
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.BlockedViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BlockedRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit = {},
    viewModel: BlockedViewModel = hiltViewModel(),
) {
    val mutedUsers by viewModel.mutedUsers.collectAsStateWithLifecycle()
    val mutedTags by viewModel.mutedTags.collectAsStateWithLifecycle()
    val localTags by viewModel.localTags.collectAsStateWithLifecycle()
    val localBlockedWorks by viewModel.localBlockedWorks.collectAsStateWithLifecycle()
    val localBlockedUsers by viewModel.localBlockedUsers.collectAsStateWithLifecycle()
    val filterSpamComments by viewModel.filterSpamComments.collectAsStateWithLifecycle()
    val commentFilterRules by viewModel.commentFilterRules.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val serverError by viewModel.serverError.collectAsStateWithLifecycle()
    var showAddTagDialog by rememberSaveable { mutableStateOf(false) }
    var showAddCommentRuleDialog by rememberSaveable { mutableStateOf(false) }

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    Scaffold(
        topBar = {
            BackTopAppBar(title = stringResource(R.string.blocked_title), onBack = onBack) {
                IconButton(onClick = { showAddTagDialog = true }) {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = stringResource(R.string.blocked_add_tag_title),
                    )
                }
                if (localTags.isNotEmpty()) {
                    TopBarClearButton(
                        text = stringResource(R.string.blocked_clear),
                        onClick = viewModel::clearLocalTags,
                    )
                }
            }
        },
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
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
                            text = stringResource(R.string.blocked_local_tags_title),
                            icon = Icons.Filled.Tag,
                            accent = SettingAccentTeal,
                        )
                        AddTagPillButton(onClick = { showAddTagDialog = true })
                    }
                    MeGroupCard {
                        BlockedSectionBody(
                            descRes = R.string.blocked_local_tags_desc,
                            isEmpty = localTags.isEmpty(),
                            emptyRes = R.string.blocked_local_tags_empty,
                        ) {
                            BlockedTagFlowRow {
                                localTags.forEach { tag ->
                                    TagPill(text = tag, onRemove = { viewModel.removeLocalTag(tag) })
                                }
                            }
                        }
                    }
                }

                    // ── 本地屏蔽作品 ──
                    item(key = "local_works_card") {
                        SectionSpacer()
                        SectionTitle(
                            text = stringResource(R.string.blocked_local_works_title),
                            icon = Icons.Filled.Block,
                            accent = SettingAccentOrange,
                        )
                        MeGroupCard {
                            BlockedSectionBody(
                                descRes = R.string.blocked_local_works_desc,
                                isEmpty = localBlockedWorks.isEmpty(),
                                emptyRes = R.string.blocked_local_works_empty,
                                contentTopSpace = Spacing.smPlus,
                            ) {
                                val sortedWorks = remember(localBlockedWorks) { localBlockedWorks.sorted() }
                                val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
                                val badgeAlpha = if (dark) 0.18f else 0.12f
                                // 键格式 "illust:123" / "novel:456"
                                sortedWorks.forEachIndexed { index, key ->
                                    val parts = key.split(':')
                                    val type = parts.getOrNull(0).orEmpty()
                                    val id = parts.getOrNull(1).orEmpty()
                                    val typeLabel = when (type) {
                                        "illust" -> stringResource(CoreUiR.string.card_target_illust)
                                        "novel" -> stringResource(CoreUiR.string.card_target_novel)
                                        else -> type
                                    }
                                    val typeAccent = resolveAccent(if (type == "novel") SettingAccentTeal else SettingAccentBlue)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = Spacing.xs),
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
                                            text = "ID $id",
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier
                                                .padding(start = Spacing.md)
                                                .weight(1f),
                                        )
                                        UnblockTextButton(onClick = { viewModel.removeLocalBlockedWork(key) })
                                    }
                                    if (index != sortedWorks.lastIndex) BlockedDivider()
                                }
                            }
                        }
                    }

                    // ── 本地屏蔽画师 ──
                    item(key = "local_users_card") {
                        SectionSpacer()
                        SectionTitle(
                            text = stringResource(R.string.blocked_local_users_title),
                            icon = Icons.Filled.PersonOff,
                            accent = SettingAccentBlue,
                        )
                        MeGroupCard {
                            BlockedSectionBody(
                                descRes = R.string.blocked_local_users_desc,
                                isEmpty = localBlockedUsers.isEmpty(),
                                emptyRes = R.string.blocked_local_users_empty,
                                contentTopSpace = Spacing.smPlus,
                            ) {
                                val sortedUsers = remember(localBlockedUsers) {
                                    localBlockedUsers.entries.sortedBy { it.key }
                                }
                                sortedUsers.forEachIndexed { index, (uid, name) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(AppShapes.large)
                                            .clickable { onOpenUser(uid) }
                                            .padding(vertical = Spacing.xs),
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
                                        UnblockTextButton(onClick = { viewModel.removeLocalBlockedUser(uid) })
                                    }
                                    if (index != sortedUsers.lastIndex) BlockedDivider()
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
                                text = stringResource(R.string.blocked_comment_filter_title),
                                icon = Icons.Filled.Comment,
                                accent = SettingAccentTeal,
                            )
                            AddTagPillButton(onClick = { showAddCommentRuleDialog = true })
                        }
                        MeGroupCard {
                            MeSwitchRow(
                                icon = Icons.Filled.FilterAlt,
                                title = stringResource(R.string.blocked_comment_spam_switch),
                                subtitle = stringResource(R.string.blocked_comment_spam_desc),
                                checked = filterSpamComments,
                                accent = SettingAccentTeal,
                                onCheckedChange = viewModel::setFilterSpamComments,
                            )
                            BlockedDivider(modifier = Modifier.padding(horizontal = Spacing.lg))
                            BlockedSectionBody(
                                descRes = R.string.blocked_comment_rules_desc,
                                isEmpty = commentFilterRules.isEmpty(),
                                emptyRes = R.string.blocked_comment_rules_empty,
                            ) {
                                BlockedTagFlowRow {
                                    commentFilterRules.forEach { rule ->
                                        TagPill(
                                            text = rule,
                                            prefix = "",
                                            onRemove = { viewModel.removeCommentFilterRule(rule) },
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
                            text = stringResource(R.string.blocked_server_title),
                            icon = Icons.Filled.Shield,
                            accent = SettingAccentViolet,
                        )
                        MeGroupCard {
                            when {
                                isLoading && mutedTags.isEmpty() && mutedUsers.isEmpty() -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = Spacing.xl),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        androidx.compose.material3.CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    }
                                }
                                serverError != null && mutedTags.isEmpty() && mutedUsers.isEmpty() -> {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(Spacing.lg),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.blocked_server_load_failed_inline),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.weight(1f),
                                        )
                                        TextButton(onClick = viewModel::load) {
                                            Text(stringResource(CoreUiR.string.retry))
                                        }
                                    }
                                }
                                else -> BlockedSectionBody(
                                    descRes = R.string.blocked_server_desc,
                                    isEmpty = mutedTags.isEmpty() && mutedUsers.isEmpty(),
                                    emptyRes = R.string.blocked_server_empty,
                                    contentTopSpace = null,
                                ) {
                                    if (mutedTags.isNotEmpty()) {
                                        Spacer(Modifier.height(Spacing.md))
                                        BlockedTagFlowRow {
                                            mutedTags.forEach { tag ->
                                                TagPill(
                                                    text = tag.translated_name ?: tag.tag_name.orEmpty(),
                                                    onRemove = null,
                                                )
                                            }
                                        }
                                    }
                                    if (mutedUsers.isNotEmpty()) {
                                        Spacer(Modifier.height(Spacing.md))
                                        mutedUsers.forEachIndexed { index, muted ->
                                            val u = muted.user
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(AppShapes.card)
                                                    .clickable(enabled = u?.id != null) {
                                                        u?.id?.let(onOpenUser)
                                                    }
                                                    .padding(vertical = Spacing.xs),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                UserAvatar(
                                                    name = u?.name,
                                                    avatarUrl = u?.profile_image_urls?.best(),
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
                                                UnblockTextButton(onClick = { viewModel.unblockUser(muted) })
                                            }
                                            if (index != mutedUsers.lastIndex) BlockedDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        }
    }

    if (showAddTagDialog) {
        BlockedInputDialog(
            titleRes = R.string.blocked_add_tag_title,
            placeholderRes = R.string.blocked_local_tags_input_hint,
            icon = Icons.Filled.Tag,
            showClearButton = true,
            onAdd = { tag ->
                viewModel.addLocalTag(tag)
                showAddTagDialog = false
            },
            onDismiss = { showAddTagDialog = false },
        )
    }

    if (showAddCommentRuleDialog) {
        BlockedInputDialog(
            titleRes = R.string.blocked_comment_add_rule_title,
            placeholderRes = R.string.blocked_comment_rule_hint,
            icon = Icons.Filled.FilterAlt,
            showClearButton = false,
            onAdd = { rule ->
                viewModel.addCommentFilterRule(rule)
                showAddCommentRuleDialog = false
            },
            onDismiss = { showAddCommentRuleDialog = false },
        )
    }
}

@Composable
private fun BlockedSectionBody(
    @StringRes descRes: Int,
    isEmpty: Boolean,
    @StringRes emptyRes: Int,
    contentTopSpace: Dp? = Spacing.md,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = Modifier.padding(Spacing.lg)) {
        Text(
            text = stringResource(descRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (isEmpty) {
            Text(
                text = stringResource(emptyRes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = Spacing.md),
            )
        } else {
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
private fun BlockedDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
    )
}

@Composable
private fun UnblockTextButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, shape = AppShapes.pill) {
        Text(
            stringResource(R.string.blocked_unblock),
            color = MaterialTheme.colorScheme.error,
        )
    }
}

@Composable
private fun BlockedInputDialog(
    @StringRes titleRes: Int,
    @StringRes placeholderRes: Int,
    icon: ImageVector,
    showClearButton: Boolean,
    onAdd: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    val submit = {
        val cleaned = draft.trim()
        if (cleaned.isNotEmpty()) onAdd(cleaned)
    }
    ConfirmDialog(
        title = stringResource(titleRes),
        confirmText = stringResource(R.string.blocked_add_tag_action),
        confirmEnabled = draft.isNotBlank(),
        onConfirm = submit,
        onDismiss = onDismiss,
        variant = ConfirmDialogVariant.WARNING,
        icon = icon,
        accent = SettingAccentTeal,
        bodyContent = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text(stringResource(placeholderRes)) },
                singleLine = true,
                shape = AppShapes.card,
                trailingIcon = if (showClearButton && draft.isNotEmpty()) {
                    {
                        IconButton(onClick = { draft = "" }) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = null,
                                modifier = Modifier.size(Sizes.s18),
                            )
                        }
                    }
                } else {
                    null
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester),
            )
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
                text = stringResource(R.string.blocked_add_tag_action),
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
    Row(
        modifier = Modifier
            .then(if (onRemove != null) Modifier.pressScale(interaction) else Modifier)
            .clip(AppShapes.pill)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .then(
                if (onRemove != null) {
                    Modifier.clickable(
                        interactionSource = interaction,
                        indication = androidx.compose.foundation.LocalIndication.current,
                        onClick = onRemove,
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
                contentDescription = stringResource(R.string.cd_delete_tag, text),
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}
