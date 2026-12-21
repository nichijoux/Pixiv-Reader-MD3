package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.state.ReaderTocItem

/**
 * 阅读器目录浮层面板：复用 [ReaderPanelSurface] 与阅读器四套独立配色，
 * 与搜索 / 快捷设置 / 进度保持一致的锚点展开风格与互斥交互。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ReaderTocPanel(
    toc: List<ReaderTocItem>,
    tocLoading: Boolean,
    currentNovelId: Long?,
    themeColors: ReaderThemeColors,
    enabled: Boolean,
    docked: Boolean,
    onJumpToChar: (Int) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onClose: () -> Unit,
) {
    val currentIndex = toc.indexOfFirst { it.novelId == currentNovelId || it.novelId == -1L }
    ReaderPanelSurface(themeColors, if (docked) Modifier.fillMaxHeight() else Modifier) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.mdPlus, vertical = Spacing.smPlus),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                if (docked) {
                    BackIconButton(onClick = onClose)
                }
                Text(
                    text = stringResource(R.string.reader_panel_toc),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = themeColors.text,
                )
                if (!tocLoading && toc.isNotEmpty()) {
                    val countText = if (currentIndex >= 0) {
                        "${currentIndex + 1} / ${toc.size}"
                    } else {
                        "${toc.size}"
                    }
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = themeColors.secondary,
                    )
                }
            }
            HorizontalDivider(
                thickness = 0.5.dp,
                color = themeColors.divider,
                modifier = Modifier.padding(horizontal = Spacing.md),
            )
            when {
                tocLoading -> Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.mdPlus, vertical = Spacing.xl),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
                ) {
                    LoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        color = themeColors.text,
                    )
                    Text(
                        text = stringResource(R.string.reader_toc_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = themeColors.secondary,
                    )
                }

                toc.isEmpty() -> Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.mdPlus, vertical = Spacing.xl),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.reader_toc_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = themeColors.secondary,
                    )
                }

                else -> {
                    val listState = rememberLazyListState()
                    LaunchedEffect(toc, currentNovelId) {
                        if (currentIndex > 2) {
                            listState.scrollToItem((currentIndex - 2).coerceAtLeast(0))
                        }
                    }
                    val haptic = rememberHapticCue()
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().then(
                            if (docked) Modifier.weight(1f) else Modifier.heightIn(max = 320.dp),
                        ),
                        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.xsPlus),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        // 页内目录项 novelId 均为 -1L，复合 key 防止 LazyColumn 重复键崩溃
                        itemsIndexed(toc, key = { index, item -> "${item.novelId}:${item.charOffset}:$index" }) { index, item ->
                            val isCurrent = item.novelId == currentNovelId && item.novelId != -1L
                            val isInDoc = item.novelId == -1L
                            val rowInteraction = remember { MutableInteractionSource() }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .pressScale(rowInteraction)
                                    .clip(AppShapes.card)
                                    .background(
                                        if (isCurrent) {
                                            themeColors.text.copy(alpha = 0.10f)
                                        } else {
                                            Color.Transparent
                                        },
                                    )
                                    .clickable(
                                        interactionSource = rowInteraction,
                                        indication = LocalIndication.current,
                                        enabled = enabled,
                                    ) {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        if (isCurrent || isInDoc) {
                                            onJumpToChar(item.charOffset)
                                        } else {
                                            onOpenNovel(item.novelId)
                                        }
                                        onClose()
                                    }
                                    .padding(horizontal = Spacing.smPlus, vertical = Spacing.smPlus),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                if (isCurrent) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .clip(CircleShape)
                                            .background(themeColors.text),
                                    )
                                } else {
                                    Text(
                                        text = "${index + 1}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = themeColors.secondary,
                                    )
                                }
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isCurrent) themeColors.text else themeColors.text.copy(alpha = 0.88f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
