package com.pixiv.reader.feature.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.ViewStream
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.PillSelectSectionHeader
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.ExpandableBottomPanel
import com.pixiv.reader.core.ui.component.layout.ExpandablePanelTriggerButton
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun BoxScope.ViewerChrome(
    illustId: Long,
    title: String,
    currentIndex: Int,
    pageCount: Int,
    showBars: Boolean,
    menuExpanded: Boolean,
    scrubberExpanded: Boolean,
    isBookmarked: Boolean,
    isOriginal: Boolean,
    isGif: Boolean,
    orientation: ViewerOrientation,
    tapPaging: Boolean,
    volumeKeyPaging: Boolean,
    onBack: () -> Unit,
    onOpenMenu: () -> Unit,
    onDismissMenu: () -> Unit,
    onToggleScrubber: () -> Unit,
    onBookmark: () -> Unit,
    onEditBookmark: () -> Unit,
    onDownloadCurrent: () -> Unit,
    onWallpaper: () -> Unit,
    onOriginal: () -> Unit,
    onJumpToPage: (Int) -> Unit,
    onOrientation: (ViewerOrientation) -> Unit,
    onTapPaging: (Boolean) -> Unit,
    onVolumeKeyPaging: ((Boolean) -> Unit)?,
    remoteActions: Boolean = true,
    canWallpaper: Boolean = true,
    preview: @Composable (Int) -> Unit,
    menuExtras: @Composable () -> Unit,
) {
    val hasMultiPage = pageCount > 1 && !isGif
    val haptic = rememberHapticCue()
    val motion = MaterialTheme.motionScheme
    AnimatedVisibility(
        visible = showBars,
        enter = slideInVertically(motion.fastEffectsSpec<IntOffset>()) { -it } + fadeIn(motion.fastEffectsSpec()),
        exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>()) { -it } + fadeOut(motion.fastEffectsSpec()),
        modifier = Modifier.align(Alignment.TopCenter),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent),
                    ),
                )
                .statusBarsPadding()
                .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BackIconButton(onClick = onBack, tint = Color.White)
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Box {
                IconButton(onClick = { onOpenMenu() }) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = stringResource(Res.string.viewer_cd_more),
                        tint = Color.White
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { onDismissMenu() },
                    // 全 App 统一浮层：高圆角 + 抬高一层容器色
                    shape = AppShapes.large,
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                ) {
                    if (remoteActions) {
                        DropdownMenuItem(
                            text = { Text(stringResource(if (isBookmarked) Res.string.viewer_menu_unbookmark else Res.string.viewer_menu_bookmark)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                    contentDescription = null,
                                )
                            },
                            onClick = { onDismissMenu(); onBookmark() },
                        )
                        // 收藏设置：公开/私密 + 标签（弹层保存）
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.bookmark_edit_title)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null) },
                            onClick = {
                                onDismissMenu()
                                onEditBookmark()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(Res.string.viewer_menu_download_original)) },
                            leadingIcon = { Icon(Icons.Filled.Download, contentDescription = null) },
                            onClick = onDownloadCurrent,
                        )
                    }
                    menuExtras()
                    if (!isGif) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            modifier = Modifier.padding(vertical = Spacing.xs),
                        )
                        PillSelectSectionHeader(stringResource(Res.string.viewer_menu_orientation_section))
                        VIEWER_ORIENTATION_OPTIONS.forEach { opt ->
                            val selected = orientation == opt.mode
                            DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = opt.icon,
                                        contentDescription = null,
                                        tint = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(Sizes.s18),
                                    )
                                },
                                text = {
                                    Text(
                                        text = stringResource(opt.labelRes),
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                },
                                trailingIcon = if (selected) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(Sizes.s18),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    onDismissMenu()
                                    onOrientation(opt.mode)
                                },
                            )
                        }
                        if (pageCount > 1) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = Spacing.xs),
                            )
                            if (onVolumeKeyPaging != null) DropdownMenuItem(
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                        contentDescription = null,
                                        tint = if (volumeKeyPaging) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(Sizes.s18),
                                    )
                                },
                                text = {
                                    Text(
                                        text = stringResource(Res.string.viewer_menu_volume_key_paging),
                                        fontWeight = if (volumeKeyPaging) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (volumeKeyPaging) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        },
                                    )
                                },
                                trailingIcon = if (volumeKeyPaging) {
                                    {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(Sizes.s18),
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClick = {
                                    onDismissMenu()
                                    onVolumeKeyPaging(!volumeKeyPaging)
                                },
                            )
                            if (orientation != ViewerOrientation.SEAMLESS) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Filled.TouchApp,
                                            contentDescription = null,
                                            tint = if (tapPaging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(Sizes.s18),
                                        )
                                    },
                                    text = {
                                        Text(
                                            text = stringResource(Res.string.viewer_menu_tap_paging),
                                            fontWeight = if (tapPaging) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (tapPaging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                        )
                                    },
                                    trailingIcon = if (tapPaging) {
                                        {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(Sizes.s18),
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.TOGGLE)
                                        onDismissMenu()
                                        onTapPaging(!tapPaging)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    AnimatedVisibility(
        visible = showBars,
        enter = slideInVertically(motion.fastEffectsSpec<IntOffset>()) { it } + fadeIn(motion.fastEffectsSpec()),
        exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>()) { it } + fadeOut(motion.fastEffectsSpec()),
        modifier = Modifier.align(Alignment.BottomCenter),
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.BottomCenter,
        ) {
            // 固定高度渐变垫底，避免展开进度面板或拖动缩略图预览时背景遮罩高度突变
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)),
                        ),
                    )
                    .navigationBarsPadding()
                    .height(116.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (hasMultiPage) {
                    ExpandableBottomPanel(
                        expanded = scrubberExpanded,
                        anchorPivotX = 0.88f,
                        modifier = Modifier
                            .widthIn(max = 312.dp)
                            .fillMaxWidth(),
                    ) {
                        ViewerPageScrubber(
                            currentIndex = currentIndex,
                            pageCount = pageCount,
                            onJumpToPage = onJumpToPage,
                            preview = preview,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = Spacing.smPlus),
                        )
                    }
                }
                Row(
                    modifier = Modifier.padding(top = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                ) {
                    ViewerActionBar(
                        illustId = illustId,
                        isBookmarked = isBookmarked,
                        isGif = isGif,
                        isOriginal = isOriginal,
                        onBookmark = onBookmark,
                        remoteActions = remoteActions,
                        canWallpaper = canWallpaper,
                        onDownload = onDownloadCurrent,
                        onWallpaper = onWallpaper,
                        onOriginal = onOriginal,
                    )
                    if (hasMultiPage) {
                        ExpandablePanelTriggerButton(
                            expanded = scrubberExpanded,
                            onClick = { onToggleScrubber() },
                            contentDescription = stringResource(
                                if (scrubberExpanded) {
                                    Res.string.viewer_cd_scrubber_collapse
                                } else {
                                    Res.string.viewer_cd_scrubber_expand
                                },
                            ),
                            containerColor = ImageScrim,
                            expandedContainerColor = Color(0xD92C2C32),
                            contentColor = Color.White,
                            borderColor = Color.White.copy(alpha = 0.14f),
                            expandedBorderColor = Color.White.copy(alpha = 0.28f),
                            size = FloatingToolbarDefaults.ContainerSize,
                            shadowElevation = 0.dp,
                            collapsedContent = {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.LinearScale,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = "${currentIndex + 1}/${pageCount}",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            fontFeatureSettings = "tnum",
                                        ),
                                        color = Color.White.copy(alpha = 0.85f),
                                        maxLines = 1,
                                        softWrap = false,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private data class ViewerOrientationOptionSpec(
    val mode: ViewerOrientation,
    val icon: ImageVector,
    val labelRes: UiStringId,
)

private val VIEWER_ORIENTATION_OPTIONS = listOf(
    ViewerOrientationOptionSpec(ViewerOrientation.HORIZONTAL, Icons.Filled.SwapHoriz, Res.string.viewer_orientation_horizontal),
    ViewerOrientationOptionSpec(ViewerOrientation.VERTICAL, Icons.Filled.SwapVert, Res.string.viewer_orientation_vertical),
    ViewerOrientationOptionSpec(ViewerOrientation.SEAMLESS, Icons.Filled.ViewStream, Res.string.viewer_orientation_seamless),
)
