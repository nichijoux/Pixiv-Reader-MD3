package com.pixiv.reader.feature.discover.ui

import android.content.Intent
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.AccentIconBadgeCircle
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.DiscoverViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun IdlePanel(
    hotTags: List<TrendingTag>,
    history: List<SearchHistoryEntity>,
    viewModel: DiscoverViewModel,
    onOpenPixivision: () -> Unit = {},
    onOpenUserRanking: () -> Unit = {},
    onOpenAiRanking: () -> Unit = {},
    onOpenEraRanking: () -> Unit = {},
    onOpenWallpaperRanking: () -> Unit = {},
) {
    var confirmClear by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<SearchHistoryEntity?>(null) }
    val savedSearches by viewModel.savedSearches.collectAsStateWithLifecycle()
    val genres by viewModel.genreOptions.collectAsStateWithLifecycle()
    val languages by viewModel.langOptions.collectAsStateWithLifecycle()

    Box(modifier = Modifier.fillMaxSize()) {
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = Spacing.lg,
                top = Spacing.lg,
                end = Spacing.lg,
                bottom = Spacing.lg + navBarBottom,
            ),
        ) {
            item(key = "discover_entries") {
                DiscoverEntries(
                    onOpenPixivision = onOpenPixivision,
                    onOpenUserRanking = onOpenUserRanking,
                    onOpenAiRanking = onOpenAiRanking,
                    onOpenEraRanking = onOpenEraRanking,
                    onOpenWallpaperRanking = onOpenWallpaperRanking,
                )
            }
            if (savedSearches.isNotEmpty()) {
                item(key = "saved_searches_title") {
                    SectionTitle(
                        text = stringResource(R.string.search_saved_title),
                        modifier = Modifier.padding(top = Spacing.sm),
                        icon = Icons.Filled.Bookmark,
                        accent = SettingAccentBlue,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                items(savedSearches) { search ->
                    val labels = listOf(stringResource(search.type.labelRes)) +
                        activeSearchFilters(search.type, search.filters, genres, languages).map { it.first }
                    val interaction = remember { MutableInteractionSource() }
                    Surface(
                        onClick = { viewModel.openSavedSearch(search) },
                        interactionSource = interaction,
                        shape = AppShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Spacing.xs)
                            .pressScale(interaction),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = Spacing.md, top = Spacing.smPlus, bottom = Spacing.smPlus, end = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            AccentIconBadge(
                                icon = Icons.Filled.Bookmark,
                                accent = SettingAccentBlue,
                                size = Sizes.s36,
                                cornerRadius = 10.dp,
                                iconSize = Sizes.s18,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = search.keyword,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = labels.joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = Spacing.xxs),
                                )
                            }
                            IconButton(onClick = { viewModel.setSearchSaved(search, false) }) {
                                Icon(
                                    imageVector = Icons.Filled.Close,
                                    contentDescription = stringResource(R.string.search_remove_saved),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(Sizes.s18),
                                )
                            }
                        }
                    }
                }
            }
            if (history.isNotEmpty()) {
                item(key = "history_title") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Spacing.sm),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SectionTitle(
                            text = stringResource(R.string.search_history_title),
                            modifier = Modifier.weight(1f),
                            icon = Icons.Filled.History,
                            accent = SettingAccentBlue,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        TextButton(onClick = {
                            confirmClear = true
                        }) {
                            Text(
                                stringResource(R.string.search_history_clear),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                item(key = "history_chips") {
                    FlowRow(
                        modifier = Modifier.padding(bottom = Spacing.sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        history.forEach { item ->
                            HistoryChip(
                                text = item.keyword,
                                onClick = { viewModel.onQueryChange(item.keyword); viewModel.search() },
                                onLongClick = { pendingDelete = item },
                            )
                        }
                    }
                }
                item {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        modifier = Modifier.padding(vertical = Spacing.sm)
                    )
                }
            }
            if (hotTags.isNotEmpty()) {
                item(key = "hot_title") {
                    SectionTitle(
                        text = stringResource(R.string.search_hot_title),
                        modifier = Modifier.padding(top = Spacing.sm),
                        icon = Icons.Filled.Whatshot,
                        accent = SettingAccentOrange,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                item(key = "hot_chips") {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        hotTags.take(6).forEachIndexed { index, tag ->
                            HotTagChip(
                                rank = index + 1,
                                label = tag.translated_name ?: tag.tag.orEmpty(),
                                onClick = {
                                    tag.tag?.let {
                                        viewModel.onQueryChange(it)
                                        viewModel.search()
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        if (confirmClear) {
            ConfirmDialog(
                title = stringResource(R.string.search_history_clear_title),
                message = stringResource(R.string.search_history_clear_message),
                confirmText = stringResource(R.string.search_history_clear),
                onConfirm = {
                    viewModel.clearHistory()
                    confirmClear = false
                },
                onDismiss = { confirmClear = false },
            )
        }
        pendingDelete?.let { entity ->
            ConfirmDialog(
                title = stringResource(R.string.search_history_delete_title),
                message = stringResource(R.string.search_history_delete_message, entity.keyword),
                confirmText = stringResource(com.pixiv.reader.core.ui.R.string.common_delete),
                onConfirm = {
                    viewModel.removeHistory(entity)
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun HistoryChip(
    text: String,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .clip(AppShapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = Spacing.md, vertical = 7.dp),
    )
}

@Composable
private fun HotTagChip(
    rank: Int,
    label: String,
    onClick: () -> Unit,
) {
    val top = rank <= 3
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "hotTagPress",
    )
    Surface(
        onClick = onClick,
        shape = AppShapes.pill,
        color = if (top) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        interactionSource = interaction,
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
        },
    ) {
        Row(
            modifier = Modifier.padding(start = Spacing.xs, end = Spacing.md, top = Spacing.xs, bottom = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            Box(
                modifier = Modifier
                    .size(Sizes.s20)
                    .background(
                        if (top) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        AppShapes.circle,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "$rank",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (top) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (top) FontWeight.SemiBold else FontWeight.Normal,
                color = if (top) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp),
            )
        }
    }
}

private data class DiscoverEntrySpec(
    val icon: androidx.compose.ui.graphics.vector.ImageVector,
    @param:StringRes val labelRes: Int,
    val accent: Color,
    val onClick: () -> Unit,
)

@Composable
private fun DiscoverEntries(
    onOpenPixivision: () -> Unit,
    onOpenUserRanking: () -> Unit,
    onOpenAiRanking: () -> Unit,
    onOpenEraRanking: () -> Unit,
    onOpenWallpaperRanking: () -> Unit,
) {
    val context = LocalContext.current
    var reverseSearchOpen by remember { mutableStateOf(false) }
    val entries = listOf(
        DiscoverEntrySpec(Icons.Filled.TravelExplore, R.string.discover_entry_pixivision, SettingAccentTeal, onOpenPixivision),
        DiscoverEntrySpec(Icons.Filled.Groups, R.string.discover_entry_user_ranking, SettingAccentPink, onOpenUserRanking),
        DiscoverEntrySpec(Icons.Filled.SmartToy, R.string.discover_entry_ai_ranking, SettingAccentViolet, onOpenAiRanking),
        DiscoverEntrySpec(Icons.Filled.History, R.string.discover_entry_era_ranking, SettingAccentAmber, onOpenEraRanking),
        DiscoverEntrySpec(Icons.Filled.Wallpaper, R.string.discover_entry_wallpaper_ranking, SettingAccentGreen, onOpenWallpaperRanking),
        DiscoverEntrySpec(Icons.Filled.ImageSearch, R.string.discover_entry_reverse_search, SettingAccentBlue) {
            reverseSearchOpen = true
        },
    )
    // 手机竖屏 2×3 对称网格；平板宽屏 3×2 对称网格
    val isCompact = currentWindowSizeClass() == WindowSizeClass.Compact
    val rows: List<List<DiscoverEntrySpec>> = if (isCompact) {
        entries.chunked(2)
    } else {
        entries.chunked(3)
    }
    if (reverseSearchOpen) {
        AlertDialog(
            onDismissRequest = { reverseSearchOpen = false },
            title = { Text(stringResource(R.string.discover_entry_reverse_search)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Text(
                        text = stringResource(R.string.discover_reverse_search_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Surface(
                        onClick = {
                            reverseSearchOpen = false
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ImageReverseSearch.SAUCENAO_HOME)))
                            }
                        },
                        shape = AppShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("SauceNAO", style = MaterialTheme.typography.titleSmall)
                            Icon(Icons.Filled.ChevronRight, contentDescription = null)
                        }
                    }
                    Surface(
                        onClick = {
                            reverseSearchOpen = false
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(ImageReverseSearch.ASCII2D_HOME)))
                            }
                        },
                        shape = AppShapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.md),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Ascii2D", style = MaterialTheme.typography.titleSmall)
                            Icon(Icons.Filled.ChevronRight, contentDescription = null)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { reverseSearchOpen = false }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = Spacing.sm)) {
        SectionTitle(
            text = stringResource(R.string.discover_entries_title),
            modifier = Modifier.padding(top = Spacing.sm),
            icon = Icons.Filled.Explore,
            accent = SettingAccentViolet,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
        )
        rows.forEachIndexed { rowIndex, rowItems ->
            if (rowIndex > 0) Spacer(Modifier.height(Spacing.sm))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                val isSingleFullRow = rowItems.size == 1
                rowItems.forEach { entry ->
                    DiscoverEntryCard(
                        icon = entry.icon,
                        label = stringResource(entry.labelRes),
                        onClick = entry.onClick,
                        modifier = Modifier.weight(1f),
                        accent = entry.accent,
                        showTrailingChevron = isSingleFullRow,
                    )
                }
            }
        }
    }
}

@Composable
private fun DiscoverEntryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
    showTrailingChevron: Boolean = false,
) {
    Row(
        modifier = modifier
            .clip(AppShapes.card)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.md, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        // 图标点缀色由 AccentIconBadgeCircle 经 resolveAccent 解析，彩色风格关闭时回退主题主色
        AccentIconBadgeCircle(
            icon = icon,
            accent = if (accent == Color.Unspecified) MaterialTheme.colorScheme.primary else accent,
            size = Sizes.s32,
            iconSize = Sizes.s18,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (showTrailingChevron) {
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Sizes.s20),
            )
        }
    }
}
