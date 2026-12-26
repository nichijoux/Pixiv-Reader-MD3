package com.pixiv.reader.feature.discover.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.search.SauceNaoMatch
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadgeCircle
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.discover.state.ReverseSearchError
import com.pixiv.reader.feature.discover.state.ReverseSearchState
import kotlin.math.roundToInt
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

private const val SAUCENAO_API_KEY_URL = "https://saucenao.com/user.php?page=search-api"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun <I : Any> ReverseSearchLayout(
    state: ReverseSearchState<I>,
    apiKey: String,
    onSaveApiKey: (String) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onPickImage: () -> Unit,
    onSubmit: (I) -> Unit,
    onBack: () -> Unit,
    onOpenExternal: (String) -> Unit,
    engines: Pair<String, String>,
    image: @Composable (String?, String?, Modifier) -> Unit,
    snackbarHost: @Composable () -> Unit = {},
) {
    val selected = state.selected != null
    val isLoading = state.busy
    val hasSearched = state.result != null
    val matches = state.result?.matches.orEmpty()
    val longRemaining = state.result?.remaining
    val error = state.error
    val onRetry = { state.selected?.let(onSubmit) ?: onPickImage() }
    var showApiKeyDialog by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(Res.string.reverse_search_title),
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showApiKeyDialog = true }) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = stringResource(Res.string.reverse_search_configure_api_key),
                            tint = if (apiKey.isNotBlank()) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                },
            )
        },
        snackbarHost = snackbarHost,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = Spacing.lg,
                    top = Spacing.md,
                    end = Spacing.lg,
                    bottom = Spacing.xl + navBarBottom,
                ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "picker_card") {
                    PickerHeaderCard(
                        selected = selected,
                        image = image,
                        isLoading = isLoading,
                        longRemaining = longRemaining,
                        onPickImage = onPickImage,
                        onRetry = onRetry,
                        onOpenSauceNaoWeb = { onOpenExternal(engines.first) },
                        onOpenAscii2dWeb = { onOpenExternal(engines.second) },
                    )
                }

                when {
                    isLoading -> {
                        item(key = "loading") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(220.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    LoadingIndicator()
                                    Text(
                                        text = stringResource(Res.string.reverse_search_loading),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }

                    error != null -> {
                        item(key = "error") {
                            val err = error
                            val msg = when (err) {
                                ReverseSearchError.RateLimited -> stringResource(Res.string.reverse_search_error_rate_limited)
                                ReverseSearchError.InvalidApiKey -> stringResource(Res.string.reverse_search_error_invalid_key)
                                ReverseSearchError.EmptyImage -> stringResource(Res.string.reverse_search_error_empty_image)
                                is ReverseSearchError.Generic -> stringResource(
                                    Res.string.reverse_search_error_generic,
                                    err.detail.ifBlank { stringResource(Res.string.load_failed) },
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                ErrorBox(
                                    message = msg,
                                    onRetry = onRetry,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = Spacing.md),
                                )
                                if (err == ReverseSearchError.RateLimited || err == ReverseSearchError.InvalidApiKey) {
                                    FilledTonalButton(
                                        onClick = { showApiKeyDialog = true },
                                        shape = AppShapes.pill,
                                    ) {
                                        Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(Sizes.s18))
                                        Text(
                                            text = stringResource(Res.string.reverse_search_configure_api_key),
                                            modifier = Modifier.padding(start = Spacing.xs),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    hasSearched && matches.isEmpty() -> {
                        item(key = "empty") {
                            EmptyBox(
                                text = stringResource(Res.string.reverse_search_empty),
                                hint = stringResource(Res.string.reverse_search_empty_hint),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = Spacing.xl),
                            )
                        }
                    }

                    matches.isNotEmpty() -> {
                        item(key = "results_header") {
                            Text(
                                text = stringResource(Res.string.reverse_search_results_count, matches.size),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = Spacing.xs),
                            )
                        }
                        itemsIndexed(
                            items = matches,
                            key = { idx, item -> "${idx}_${item.pixivId ?: item.thumbnailUrl ?: idx}" },
                        ) { _, match ->
                            SauceNaoMatchCard(
                                match = match,
                                image = image,
                                onOpenIllust = onOpenIllust,
                                onOpenUser = onOpenUser,
                                onOpenExternal = onOpenExternal,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showApiKeyDialog) {
        SauceNaoApiKeyDialog(
            initialKey = apiKey,
            onSave = {
                onSaveApiKey(it.trim())
                showApiKeyDialog = false
            },
            onOpenGuide = { onOpenExternal(SAUCENAO_API_KEY_URL) },
            onDismiss = { showApiKeyDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickerHeaderCard(
    selected: Boolean,
    image: @Composable (String?, String?, Modifier) -> Unit,
    isLoading: Boolean,
    longRemaining: Int?,
    onPickImage: () -> Unit,
    onRetry: () -> Unit,
    onOpenSauceNaoWeb: () -> Unit,
    onOpenAscii2dWeb: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (selected) {
                    image(
                        null, null, Modifier
                            .size(72.dp)
                            .clip(AppShapes.card)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                } else {
                    AccentIconBadgeCircle(
                        icon = Icons.Filled.ImageSearch,
                        accent = SettingAccentBlue,
                        size = 56.dp,
                        iconSize = Sizes.s28,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .animateContentSize(MaterialTheme.motionScheme.fastSpatialSpec()),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Text(
                        text = stringResource(
                            if (!selected) Res.string.reverse_search_pick_title
                            else Res.string.reverse_search_selected_title,
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    // 选图后收起说明，让结果优先占据首屏
                    val motionScheme = MaterialTheme.motionScheme
                    AnimatedVisibility(
                        visible = !selected,
                        enter = expandVertically(motionScheme.fastSpatialSpec()) + fadeIn(motionScheme.fastEffectsSpec()),
                        exit = shrinkVertically(motionScheme.fastSpatialSpec()) + fadeOut(motionScheme.fastEffectsSpec()),
                    ) {
                        Text(
                            text = stringResource(Res.string.reverse_search_pick_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (longRemaining != null) {
                        Text(
                            text = stringResource(Res.string.reverse_search_quota_remaining, longRemaining),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
            val haptic = rememberHapticCue()
            val pickInteraction = remember { MutableInteractionSource() }
            val retryInteraction = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Button(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onPickImage()
                    },
                    enabled = !isLoading,
                    interactionSource = pickInteraction,
                    shape = AppShapes.pill,
                    modifier = Modifier
                        .weight(1f)
                        .pressScale(pickInteraction),
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(Sizes.s18))
                    Text(
                        text = stringResource(
                            if (!selected) Res.string.reverse_search_pick_button
                            else Res.string.reverse_search_change_button,
                        ),
                        modifier = Modifier.padding(start = Spacing.xsPlus),
                    )
                }
                if (selected) {
                    FilledTonalButton(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onRetry()
                        },
                        enabled = !isLoading,
                        interactionSource = retryInteraction,
                        shape = AppShapes.pill,
                        modifier = Modifier.pressScale(retryInteraction),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(Sizes.s18))
                        Text(
                            text = stringResource(Res.string.reverse_search_retry),
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                ExternalEngineChip(label = "SauceNAO", onClick = onOpenSauceNaoWeb)
                ExternalEngineChip(label = "Ascii2D", onClick = onOpenAscii2dWeb)
            }
        }
    }
}

@Composable
private fun ExternalEngineChip(
    label: String,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        interactionSource = interactionSource,
        shape = AppShapes.pill,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.pressScale(interactionSource),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xsPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SauceNaoMatchCard(
    match: SauceNaoMatch,
    image: @Composable (String?, String?, Modifier) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenExternal: (String) -> Unit,
) {
    val similarityAccent = when {
        match.similarity >= 80.0 -> resolveAccent(SettingAccentGreen)
        match.similarity >= 60.0 -> resolveAccent(SettingAccentAmber)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badgeAlpha = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) 0.18f else 0.12f
    val haptic = rememberHapticCue()
    val tenths = (match.similarity * 10).roundToInt()
    val similarityText = "${tenths / 10}.${tenths % 10}%"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                if (!match.thumbnailUrl.isNullOrBlank()) {
                    image(
                        match.thumbnailUrl, match.title, Modifier
                            .size(76.dp)
                            .clip(AppShapes.card)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(AppShapes.card)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Image,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                    ) {
                        Text(
                            text = similarityText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = similarityAccent,
                            modifier = Modifier
                                .clip(AppShapes.pill)
                                .background(similarityAccent.copy(alpha = badgeAlpha))
                                .padding(horizontal = Spacing.sm, vertical = 2.dp),
                        )
                        if (match.indexName.isNotBlank()) {
                            Text(
                                text = match.indexName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(
                        text = match.title?.takeIf { it.isNotBlank() }
                            ?: match.pixivId?.let { "Pixiv #$it" }
                            ?: stringResource(Res.string.reverse_search_untitled),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    val authorName = match.authorName
                    if (!authorName.isNullOrBlank()) {
                        Text(
                            text = authorName,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                match.pixivId?.let { pid ->
                    val illustInteraction = remember { MutableInteractionSource() }
                    Button(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onOpenIllust(pid)
                        },
                        interactionSource = illustInteraction,
                        shape = AppShapes.pill,
                        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xsPlus),
                        modifier = Modifier.pressScale(illustInteraction),
                    ) {
                        Text(
                            text = stringResource(Res.string.reverse_search_open_illust, pid),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
                match.memberId?.let { uid ->
                    val authorInteraction = remember { MutableInteractionSource() }
                    FilledTonalButton(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onOpenUser(uid)
                        },
                        interactionSource = authorInteraction,
                        shape = AppShapes.pill,
                        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xsPlus),
                        modifier = Modifier.pressScale(authorInteraction),
                    ) {
                        Icon(Icons.Filled.Person, contentDescription = null, modifier = Modifier.size(Sizes.s16))
                        Text(
                            text = stringResource(Res.string.reverse_search_open_author),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                }
                match.externalUrls.firstOrNull()?.let { extUrl ->
                    val extInteraction = remember { MutableInteractionSource() }
                    OutlinedButton(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onOpenExternal(extUrl)
                        },
                        interactionSource = extInteraction,
                        shape = AppShapes.pill,
                        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xsPlus),
                        modifier = Modifier.pressScale(extInteraction),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(Sizes.s16),
                        )
                        Text(
                            text = stringResource(Res.string.reverse_search_open_source),
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(start = Spacing.xs),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SauceNaoApiKeyDialog(
    initialKey: String,
    onSave: (String) -> Unit,
    onOpenGuide: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by remember(initialKey) { mutableStateOf(initialKey) }
    ConfirmDialog(
        title = stringResource(Res.string.reverse_search_configure_api_key),
        confirmText = stringResource(Res.string.common_confirm),
        onConfirm = { onSave(draft) },
        onDismiss = onDismiss,
        variant = ConfirmDialogVariant.NEUTRAL,
        icon = Icons.Filled.Key,
        accent = SettingAccentBlue,
        bodyContent = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    text = stringResource(Res.string.reverse_search_api_key_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                PixivTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    placeholder = stringResource(Res.string.reverse_search_api_key_hint),
                    isPassword = true,
                    showClear = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = onOpenGuide) {
                    Text(stringResource(Res.string.reverse_search_get_api_key))
                }
            }
        },
    )
}
