package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.BackIconButton
import com.pixiv.reader.core.ui.component.layout.ExpandableBottomPanel
import com.pixiv.reader.core.ui.component.layout.ExpandablePanelTriggerButton
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.feature.reader.state.ReaderMarkerLookupState
import com.pixiv.reader.feature.reader.state.ReaderPanel
import com.pixiv.reader.feature.reader.state.readerPanelAnchorPivotX
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun BoxScope.ReaderBar(visible: Boolean, top: Boolean, content: @Composable () -> Unit) {
    val motion = MaterialTheme.motionScheme
    val offset: (Int) -> Int = { if (top) -it else it }
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(motion.fastEffectsSpec<IntOffset>(), initialOffsetY = offset) +
            fadeIn(motion.fastEffectsSpec()),
        exit = slideOutVertically(motion.fastEffectsSpec<IntOffset>(), targetOffsetY = offset) +
            fadeOut(motion.fastEffectsSpec()),
        modifier = if (top) Modifier.align(Alignment.TopCenter) else Modifier.align(Alignment.BottomCenter).imePadding(),
    ) { content() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderTopBar(
    themeColors: ReaderThemeColors,
    title: String,
    isOffline: Boolean,
    isBookmarked: Boolean,
    isMarked: Boolean,
    markerLookup: ReaderMarkerLookupState,
    isWatchlisted: Boolean,
    canWatch: Boolean,
    onBack: () -> Unit,
    onOpenDetail: (() -> Unit)?,
    onToggleBookmark: () -> Unit,
    onToggleMark: () -> Unit,
    onToggleWatchlist: () -> Unit,
    translating: Boolean,
    onTranslation: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var menuOpen by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(themeColors.topBar),
    ) {
        TopAppBar(
            modifier = Modifier.statusBarsPadding(),
            title = {
                val titleModifier = if (onOpenDetail != null) {
                    val interaction = remember { MutableInteractionSource() }
                    val haptic = rememberHapticCue()
                    Modifier
                        .height(48.dp)
                        .pressScale(interaction)
                        .clip(AppShapes.small)
                        .clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                            onClickLabel = stringResource(Res.string.reader_open_novel_detail),
                        ) {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onOpenDetail()
                        }
                } else Modifier
                Row(modifier = titleModifier, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = themeColors.text,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isOffline) {
                        Text(
                            text = stringResource(Res.string.reader_local_badge),
                            style = MaterialTheme.typography.labelSmall,
                            color = themeColors.text.copy(alpha = 0.7f),
                            modifier = Modifier.padding(start = Spacing.xsPlus),
                        )
                    }
                    if (onOpenDetail != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = themeColors.secondary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            },
            navigationIcon = { BackIconButton(onClick = onBack, tint = themeColors.text) },
            actions = {
                if (onTranslation != null) {
                    IconButton(onClick = onTranslation) {
                        Icon(
                            imageVector = Icons.Filled.Translate,
                            contentDescription = stringResource(
                                if (translating) Res.string.reader_translate_close else Res.string.reader_translate_title,
                            ),
                            tint = themeColors.text,
                        )
                    }
                }
                if (!isOffline) {
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = stringResource(Res.string.reader_cd_more),
                                tint = themeColors.text
                            )
                        }
                        DropdownMenu(
                            expanded = menuOpen,
                            onDismissRequest = { menuOpen = false },
                            shape = AppShapes.large,
                            containerColor = themeColors.topBar,
                            border = BorderStroke(0.5.dp, themeColors.text.copy(alpha = 0.12f)),
                        ) {
                            ToggleMenuItem(
                                active = isBookmarked,
                                activeLabelRes = Res.string.reader_menu_unbookmark,
                                inactiveLabelRes = Res.string.reader_menu_bookmark,
                                activeIcon = Icons.Filled.Favorite,
                                inactiveIcon = Icons.Filled.FavoriteBorder,
                                themeColors = themeColors,
                                onClick = { menuOpen = false; onToggleBookmark() },
                            )
                            ToggleMenuItem(
                                active = markerLookup == ReaderMarkerLookupState.READY && isMarked,
                                activeLabelRes = Res.string.reader_menu_remove_mark,
                                inactiveLabelRes = if (markerLookup == ReaderMarkerLookupState.FAILED) {
                                    Res.string.retry
                                } else {
                                    Res.string.reader_menu_add_mark
                                },
                                activeIcon = Icons.Filled.Bookmark,
                                inactiveIcon = Icons.Filled.BookmarkBorder,
                                themeColors = themeColors,
                                enabled = markerLookup != ReaderMarkerLookupState.CHECKING,
                                onClick = { menuOpen = false; onToggleMark() },
                            )
                            ToggleMenuItem(
                                active = isWatchlisted,
                                activeLabelRes = Res.string.reader_menu_unwatch,
                                inactiveLabelRes = Res.string.reader_menu_watch,
                                activeIcon = Icons.Filled.Notifications,
                                inactiveIcon = Icons.Filled.NotificationsNone,
                                themeColors = themeColors,
                                enabled = canWatch,
                                onClick = { menuOpen = false; onToggleWatchlist() },
                            )
                        }
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Color.Transparent,
                scrolledContainerColor = Color.Transparent,
            ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(themeColors.text.copy(alpha = 0.10f))
                .align(Alignment.BottomCenter),
        )
    }
}

@Composable
fun ReaderBottomToolBar(
    themeColors: ReaderThemeColors,
    paper: ReaderPaperState,
    pageMode: ReaderPageMode,
    percentage: Int,
    documentLength: Int?,
    activePanel: ReaderPanel?,
    onTogglePanel: (ReaderPanel) -> Unit,
    onJump: (Int) -> Unit,
    canPrevChapter: Boolean,
    canNextChapter: Boolean,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    tocContent: @Composable (Boolean) -> Unit,
    searchContent: @Composable (Boolean) -> Unit,
    appearanceContent: @Composable (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val (index, total) = paper.pageInfo
    val paged = pageMode != ReaderPageMode.SCROLL && total > 0
    val progressFraction = if (paged) (index + 0.5f) / total else percentage / 100f
    val progressLabel = if (paged) "${index + 1} / $total" else "$percentage%"
    val navBarStyle = LocalBottomNavBarStyle.current
    val floating = navBarStyle == BottomNavBarStyle.FLOATING_CAPSULE
    val hairlineColor = themeColors.text.copy(alpha = 0.12f)
    val progressExpanded = activePanel == ReaderPanel.PROGRESS
    val onToggleProgress = { onTogglePanel(ReaderPanel.PROGRESS) }
    val panelContent: @Composable (Modifier) -> Unit = { panelModifier ->
        ReaderToolbarPanel(
            activePanel = activePanel,
            floating = floating,
            modifier = panelModifier,
            tocContent = tocContent,
            searchContent = searchContent,
            appearanceContent = appearanceContent,
            progressContent = {
                ReaderProgressPanelCard(
                    themeColors = themeColors,
                    progressFraction = progressFraction,
                    progressLabel = progressLabel,
                    onSeekFinished = { fraction ->
                        if (progressExpanded && documentLength != null) {
                            onJump(paper.seekTarget(fraction, documentLength))
                        }
                    },
                    canPrevChapter = progressExpanded && canPrevChapter,
                    canNextChapter = progressExpanded && canNextChapter,
                    onPrevChapter = onPrevChapter,
                    onNextChapter = onNextChapter,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    }

    if (floating) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.md),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                panelContent(Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                ) {
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(READER_BAR_HEIGHT),
                        shape = AppShapes.pill,
                        color = themeColors.topBar,
                        shadowElevation = 6.dp,
                        border = BorderStroke(0.5.dp, hairlineColor),
                    ) {
                        ReaderToolBar(
                            themeColors = themeColors,
                            activePanel = activePanel,
                            onTogglePanel = onTogglePanel,
                            showProgressAction = false,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = Spacing.xs),
                        )
                    }
                    ExpandablePanelTriggerButton(
                        expanded = progressExpanded,
                        onClick = onToggleProgress,
                        contentDescription = stringResource(
                            if (progressExpanded) {
                                Res.string.reader_cd_progress_collapse
                            } else {
                                Res.string.reader_cd_progress_expand
                            },
                        ),
                        containerColor = themeColors.topBar,
                        expandedContainerColor = lerp(themeColors.topBar, themeColors.text, 0.12f),
                        contentColor = themeColors.text,
                        borderColor = hairlineColor,
                        expandedBorderColor = themeColors.text.copy(alpha = 0.24f),
                        size = READER_BAR_HEIGHT,
                        shadowElevation = 6.dp,
                        collapsedContent = {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LinearScale,
                                    contentDescription = null,
                                    tint = themeColors.text,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "${(progressFraction.coerceIn(0f, 1f) * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = themeColors.text.copy(alpha = 0.8f),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        },
                    )
                }
            }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            panelContent(
                Modifier
                    .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg),
            )
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = themeColors.topBar,
                shadowElevation = 3.dp,
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(hairlineColor)
                            .align(Alignment.TopCenter),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding(),
                        contentAlignment = Alignment.Center,
                    ) {
                        ReaderToolBar(
                            themeColors = themeColors,
                            activePanel = activePanel,
                            onTogglePanel = onTogglePanel,
                            showProgressAction = true,
                            modifier = Modifier
                                .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                .fillMaxWidth()
                                .height(READER_BAR_HEIGHT)
                                .padding(horizontal = Spacing.sm),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderToolbarPanel(
    activePanel: ReaderPanel?,
    floating: Boolean,
    modifier: Modifier,
    tocContent: @Composable (Boolean) -> Unit,
    progressContent: @Composable () -> Unit,
    searchContent: @Composable (Boolean) -> Unit,
    appearanceContent: @Composable (Boolean) -> Unit,
) {
    var outgoingPanel by remember { mutableStateOf<ReaderPanel?>(null) }
    SideEffect { if (activePanel != null) outgoingPanel = activePanel }
    val shownPanel = activePanel ?: outgoingPanel
    val motion = MaterialTheme.motionScheme
    ExpandableBottomPanel(
        expanded = activePanel != null,
        anchorPivotX = readerPanelAnchorPivotX(shownPanel, floating),
        modifier = modifier
            .padding(bottom = Spacing.smPlus)
            .animateContentSize(motion.defaultSpatialSpec()),
    ) {
        AnimatedContent(
            targetState = shownPanel,
            transitionSpec = {
                fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
            },
            label = "readerToolbarPanelSwitch",
        ) { panel ->
            when (panel) {
                ReaderPanel.TOC -> tocContent(activePanel == ReaderPanel.TOC)
                ReaderPanel.PROGRESS -> progressContent()
                ReaderPanel.SEARCH -> searchContent(activePanel == ReaderPanel.SEARCH)
                ReaderPanel.APPEARANCE -> appearanceContent(activePanel == ReaderPanel.APPEARANCE)
                null -> Unit
            }
        }
    }
}

@Composable
internal fun ReaderPanelSurface(
    themeColors: ReaderThemeColors,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val floating = LocalBottomNavBarStyle.current == BottomNavBarStyle.FLOATING_CAPSULE
    val panelShape = if (floating) RoundedCornerShape(24.dp) else RoundedCornerShape(20.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = panelShape,
        color = themeColors.topBar,
        contentColor = themeColors.text,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, themeColors.text.copy(alpha = 0.12f)),
        content = content,
    )
}

@Composable
private fun ReaderProgressPanelCard(
    themeColors: ReaderThemeColors,
    progressFraction: Float,
    progressLabel: String,
    onSeekFinished: (Float) -> Unit,
    canPrevChapter: Boolean,
    canNextChapter: Boolean,
    onPrevChapter: () -> Unit,
    onNextChapter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 拖动期间由卡片顶栏实时显示拖拽百分比，松手后恢复外部页码/进度文案
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val shownText = dragValue?.let { "${(it * 100).toInt()}%" } ?: progressLabel

    ReaderPanelSurface(themeColors = themeColors, modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.smPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(Res.string.reader_bar_progress),
                    style = MaterialTheme.typography.labelMedium,
                    color = themeColors.text.copy(alpha = 0.65f),
                )
                Text(
                    text = shownText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (dragValue != null) FontWeight.SemiBold else FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (dragValue != null) themeColors.text else themeColors.text.copy(alpha = 0.85f),
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                ReaderChapterButton(
                    enabled = canPrevChapter,
                    forward = false,
                    themeColors = themeColors,
                    onClick = onPrevChapter,
                )
                ReaderDotSlider(
                    fraction = progressFraction,
                    dragValue = dragValue,
                    onDragValueChange = { dragValue = it },
                    dotColor = themeColors.text.copy(alpha = 0.45f),
                    thumbColor = themeColors.text,
                    capsuleColor = themeColors.text.copy(alpha = 0.06f),
                    onSeekFinished = onSeekFinished,
                    modifier = Modifier.weight(1f),
                )
                ReaderChapterButton(
                    enabled = canNextChapter,
                    forward = true,
                    themeColors = themeColors,
                    onClick = onNextChapter,
                )
            }
        }
    }
}

@Composable
private fun ReaderDotSlider(
    fraction: Float,
    dragValue: Float?,
    onDragValueChange: (Float?) -> Unit,
    dotColor: Color,
    thumbColor: Color,
    capsuleColor: Color,
    onSeekFinished: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnSeekFinished by rememberUpdatedState(onSeekFinished)
    val currentOnDragValueChange by rememberUpdatedState(onDragValueChange)
    val currentDragValue by rememberUpdatedState(dragValue)
    val value = (dragValue ?: fraction).coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .height(CAPSULE_HEIGHT)
            .background(capsuleColor, AppShapes.pill)
            .pointerInput(Unit) {
                // 经 rememberUpdatedState 读取最新回调，避免 pointerInput(Unit) 捕获陈旧闭包
                detectTapGestures { offset ->
                    if (size.width <= 0) return@detectTapGestures
                    currentOnSeekFinished((offset.x / size.width.toFloat()).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        if (size.width <= 0) return@detectHorizontalDragGestures
                        currentOnDragValueChange(
                            (change.position.x / size.width.toFloat()).coerceIn(0f, 1f),
                        )
                    },
                    onDragEnd = {
                        currentDragValue?.let(currentOnSeekFinished)
                        currentOnDragValueChange(null)
                    },
                    onDragCancel = { currentOnDragValueChange(null) },
                )
            },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val pad = THUMB_SIZE.toPx() / 2f
            val dotRadius = 2.dp.toPx()
            val gap = 11.dp.toPx()
            val span = size.width - pad * 2
            val count = (span / gap).toInt().coerceAtLeast(1)
            val step = span / count
            val cy = size.height / 2f
            for (i in 0..count) {
                drawCircle(color = dotColor, radius = dotRadius, center = Offset(pad + i * step, cy))
            }
            val thumbX = pad + value * span
            val thumbR = THUMB_SIZE.toPx() / 2f
            drawCircle(color = thumbColor, radius = thumbR, center = Offset(thumbX, cy))
            drawCircle(
                color = dotColor,
                radius = 3.dp.toPx(),
                center = Offset(thumbX, cy),
            )
        }
    }
}

private val CAPSULE_HEIGHT = 52.dp

private val THUMB_SIZE = 32.dp

@Composable
private fun ReaderChapterButton(
    enabled: Boolean,
    forward: Boolean,
    themeColors: ReaderThemeColors,
    onClick: () -> Unit,
) {
    FilledIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(CAPSULE_HEIGHT),
        shape = CircleShape,
        colors = IconButtonDefaults.filledIconButtonColors(
            containerColor = themeColors.text.copy(alpha = 0.08f),
            contentColor = themeColors.text,
            disabledContainerColor = themeColors.text.copy(alpha = 0.04f),
            disabledContentColor = themeColors.text.copy(alpha = 0.3f),
        ),
    ) {
        Icon(
            imageVector = if (forward) {
                Icons.Filled.SkipNext
            } else {
                Icons.Filled.SkipPrevious
            },
            contentDescription = stringResource(
                if (forward) Res.string.reader_cd_next_chapter else Res.string.reader_cd_prev_chapter
            ),
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
private fun ReaderToolBar(
    themeColors: ReaderThemeColors,
    activePanel: ReaderPanel?,
    onTogglePanel: (ReaderPanel) -> Unit,
    showProgressAction: Boolean,
    modifier: Modifier = Modifier,
) {
    val haptic = rememberHapticCue()
    val progressExpanded = activePanel == ReaderPanel.PROGRESS
    val toggleWithHaptic: (ReaderPanel) -> Unit = { panel ->
        haptic(PixivHaptics.HapticCue.TOGGLE)
        onTogglePanel(panel)
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReaderToolBarAction(
            icon = if (activePanel == ReaderPanel.TOC) Icons.Filled.KeyboardArrowDown else Icons.AutoMirrored.Filled.List,
            label = stringResource(Res.string.reader_panel_toc),
            contentColor = themeColors.text,
            active = activePanel == ReaderPanel.TOC,
            onClick = { toggleWithHaptic(ReaderPanel.TOC) },
            modifier = Modifier.weight(1f),
        )
        ReaderToolBarAction(
            icon = if (activePanel == ReaderPanel.SEARCH) Icons.Filled.KeyboardArrowDown else Icons.Filled.Search,
            label = stringResource(Res.string.reader_cd_search),
            contentColor = themeColors.text,
            active = activePanel == ReaderPanel.SEARCH,
            onClick = { toggleWithHaptic(ReaderPanel.SEARCH) },
            modifier = Modifier.weight(1f),
        )
        ReaderToolBarAction(
            icon = if (activePanel == ReaderPanel.APPEARANCE) Icons.Filled.KeyboardArrowDown else Icons.Filled.Settings,
            label = stringResource(Res.string.reader_bar_settings),
            contentColor = themeColors.text,
            active = activePanel == ReaderPanel.APPEARANCE,
            onClick = { toggleWithHaptic(ReaderPanel.APPEARANCE) },
            modifier = Modifier.weight(1f),
        )
        if (showProgressAction) {
            ReaderToolBarAction(
                icon = if (progressExpanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.LinearScale,
                label = stringResource(Res.string.reader_bar_progress),
                contentColor = themeColors.text,
                active = progressExpanded,
                onClick = { toggleWithHaptic(ReaderPanel.PROGRESS) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ReaderToolBarAction(
    icon: ImageVector,
    label: String,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val activeBg by animateColorAsState(
        targetValue = if (active) contentColor.copy(alpha = 0.10f) else Color.Transparent,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "readerToolActionActiveBg",
    )
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val scaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    Column(
        modifier = modifier
            .fillMaxHeight()
            .padding(vertical = 4.dp, horizontal = 2.dp)
            .pressScale(interactionSource, pressedScale = 0.93f)
            .clip(AppShapes.pill)
            .background(activeBg)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        AnimatedContent(
            targetState = icon,
            transitionSpec = {
                (fadeIn(animationSpec = fadeSpec) +
                    scaleIn(initialScale = 0.78f, animationSpec = scaleSpec)) togetherWith
                    (fadeOut(animationSpec = fadeSpec) +
                        scaleOut(targetScale = 0.78f, animationSpec = scaleSpec))
            },
            label = "readerToolActionIconMorph",
        ) { targetIcon ->
            Icon(
                imageVector = targetIcon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(21.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = contentColor.copy(alpha = if (active) 1f else 0.85f),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.xxs),
        )
    }
}

val READER_BAR_HEIGHT = 60.dp

@Composable
private fun ToggleMenuItem(
    active: Boolean,
    activeLabelRes: UiStringId,
    inactiveLabelRes: UiStringId,
    activeIcon: ImageVector,
    inactiveIcon: ImageVector,
    themeColors: ReaderThemeColors,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val disabledColor = themeColors.secondary.copy(alpha = 0.55f)
    DropdownMenuItem(
        text = { Text(stringResource(if (active) activeLabelRes else inactiveLabelRes)) },
        leadingIcon = { Icon(if (active) activeIcon else inactiveIcon, contentDescription = null) },
        enabled = enabled,
        colors = MenuDefaults.itemColors(
            textColor = themeColors.text,
            leadingIconColor = themeColors.text,
            disabledTextColor = disabledColor,
            disabledLeadingIconColor = disabledColor,
        ),
        onClick = onClick,
    )
}

@Composable
fun BoxScope.ReaderStatusBar(title: String, pageInfo: Pair<Int, Int>, themeColors: ReaderThemeColors) {
    // 底部信息条（常驻，工具栏弹出时被其覆盖）：左侧章节标题 + 右侧 第 x/y 页
    Box(
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .fillMaxWidth()
            .navigationBarsPadding()
            .height(READER_STATUS_BAR_HEIGHT)
            .padding(horizontal = Spacing.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                // 随当前阅读器主题文字色自适应，防止系统浅色时夜间/黑底阅读模式下文字隐形。
                color = themeColors.text.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (pageInfo.second > 0) {
                Text(
                    text = "${pageInfo.first + 1} / ${pageInfo.second}",
                    style = MaterialTheme.typography.labelMedium,
                    color = themeColors.text.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = Spacing.md),
                )
            }
        }
    }
}
