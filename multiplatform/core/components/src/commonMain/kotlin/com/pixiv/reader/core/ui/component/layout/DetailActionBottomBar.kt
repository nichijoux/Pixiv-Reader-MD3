package com.pixiv.reader.core.ui.component.layout

import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

data class DetailBottomAction(
    val icon: ImageVector,
    val label: String,
    val active: Boolean = false,
    val enabled: Boolean = true,
    val accent: Color = Color.Unspecified,
    val activeIconTint: Color? = null,
    val iconModifier: Modifier = Modifier,
    val tourTarget: AppTourTarget? = null,
    val onLongClick: (() -> Unit)? = null,
    val onClick: () -> Unit,
)

/** 覆盖式详情底栏为下方滚动内容预留的恒定净空（不含系统导航栏 inset），与主壳底栏几何一致。 */
fun computeDetailActionBarBottomPadding(style: BottomNavBarStyle): Dp = when (style) {
    BottomNavBarStyle.DOCKED -> NavBarHeight
    BottomNavBarStyle.FLOATING_CAPSULE -> FloatingNavBarHeight + FloatingNavBottomMargin
}

val floatingDetailActionsEnabled: Boolean
    @Composable get() = LocalBottomNavBarStyle.current == BottomNavBarStyle.FLOATING_CAPSULE

/** 贴边样式保留原位操作。悬浮时只监听所在栏的滚动，列表另行处理系统栏。 */
@Composable
fun DetailActionOverlay(
    actions: List<DetailBottomAction>,
    modifier: Modifier = Modifier,
    scrollKey: Any? = null,
    content: @Composable (bottomPadding: Dp) -> Unit,
) {
    val controller = if (floatingDetailActionsEnabled && actions.isNotEmpty()) {
        key(scrollKey) { rememberBottomBarAutoHideController() }
    } else null
    Box(
        modifier.fillMaxSize().then(
            if (controller != null) Modifier.nestedScroll(controller.connection) else Modifier,
        ),
    ) {
        content(if (controller != null) computeDetailActionBarBottomPadding(LocalBottomNavBarStyle.current) else 0.dp)
        if (controller != null) {
            DetailActionBottomBar(
                actions = actions,
                visible = controller.isVisible || LocalAppTourRevealState.current?.isVisible == true,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

/**
 * 详情页统一底部操作栏（插画详情 / 小说详情 / 详情 pane 共用）：
 * 跟随 [LocalBottomNavBarStyle] 在贴边栏与悬浮胶囊间切换，并支持配合 [BottomBarAutoHideController] 滚动自动显隐。
 */
@Composable
fun DetailActionBottomBar(
    actions: List<DetailBottomAction>,
    modifier: Modifier = Modifier,
    visible: Boolean = true,
    style: BottomNavBarStyle = LocalBottomNavBarStyle.current,
    panelAction: BottomBarPanelAction? = null,
    panelState: BottomBarPanelState = remember { BottomBarPanelState() },
) {
    if (actions.isEmpty()) return
    val panelAvailable = visible && panelAction?.enabled == true
    SideEffect { panelState.updateAvailability(panelAvailable) }
    BackHandler(enabled = panelAvailable && panelState.expanded) { panelState.dismiss() }
    val hiddenFraction by animateFloatAsState(
        targetValue = if (visible) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "detailActionBarAutoHide",
    )
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val scaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    AnimatedContent(
        targetState = style,
        modifier = modifier,
        transitionSpec = {
            (fadeIn(animationSpec = fadeSpec) +
                scaleIn(initialScale = 0.96f, animationSpec = scaleSpec)) togetherWith
                fadeOut(animationSpec = fadeSpec)
        },
        label = "detailActionBarStyleSwitch",
    ) { currentStyle ->
        val hideDistance = bottomBarHeightPx(computeDetailActionBarBottomPadding(currentStyle))
        val animatedModifier = Modifier.graphicsLayer {
            val rawTranslationY = hideDistance * hiddenFraction
            // 贴边栏钳制下限 0，避免回弹时底缘短暂悬空露缝。
            translationY = if (currentStyle == BottomNavBarStyle.DOCKED) {
                rawTranslationY.coerceAtLeast(0f)
            } else {
                rawTranslationY
            }
            alpha = (1f - hiddenFraction).coerceIn(0f, 1f)
        }

        val navInsetModifier = Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets)
        val panelEnabled = currentStyle == style && panelAvailable
        when (currentStyle) {
            BottomNavBarStyle.DOCKED -> {
                Box(modifier = animatedModifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    if (panelAction != null) {
                        Box(
                            navInsetModifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.sm),
                            contentAlignment = Alignment.BottomEnd,
                        ) {
                            BottomBarPanelOverlay(
                                action = panelAction,
                                panelState = panelState,
                                enabled = panelEnabled,
                                anchorEndInset = NavBarHeight / 2,
                                bottomPadding = NavBarHeight + Spacing.smPlus,
                            )
                        }
                    }
                    val dockedActions = if (panelAction == null) actions else actions + DetailBottomAction(
                        icon = if (panelState.expanded) Icons.Filled.KeyboardArrowDown else panelAction.icon,
                        label = stringResource(panelAction.labelRes),
                        active = panelState.expanded,
                        enabled = panelEnabled,
                        onClick = { panelState.toggle(panelEnabled) },
                    )
                    DockedDetailActionBar(dockedActions, navInsetModifier)
                }
            }
            BottomNavBarStyle.FLOATING_CAPSULE -> BoxWithConstraints(
                modifier = animatedModifier.fillMaxWidth(),
                contentAlignment = Alignment.BottomCenter,
            ) {
                val barWidth = if (panelAction == null) {
                    minOf(FloatingNavMaxWidth, 120.dp * actions.size)
                } else FloatingNavMaxWidth
                // 仅在胶囊占满内容栏时淡出底下的文字，避免宽屏左侧目录也被蒙住。
                if (maxWidth <= barWidth + FloatingNavHorizontalMargin * 2) {
                    val surface = MaterialTheme.colorScheme.surface
                    Box(
                        Modifier.fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    0f to surface.copy(alpha = 0f),
                                    0.48f to surface.copy(alpha = 0.74f),
                                    1f to surface.copy(alpha = 0.94f),
                                ),
                            )
                            .then(navInsetModifier)
                            .height(computeDetailActionBarBottomPadding(currentStyle) + Spacing.xl),
                    )
                }
                FloatingBottomBar(
                    action = panelAction,
                    panelState = panelState,
                    enabled = panelEnabled,
                    navInsetModifier = navInsetModifier,
                    maxWidth = barWidth,
                ) {
                    DetailActionItemsRow(
                        actions = actions,
                        floating = true,
                        modifier = Modifier.fillMaxSize().padding(FloatingNavInnerPadding),
                    )
                }
            }
        }
    }
}

@Composable
private fun DockedDetailActionBar(
    actions: List<DetailBottomAction>,
    navInsetModifier: Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colorScheme.surfaceContainer,
        shadowElevation = 3.dp,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(colorScheme.outlineVariant.copy(alpha = 0.35f))
                    .align(Alignment.TopCenter),
            )
            Box(
                modifier = Modifier.fillMaxWidth().then(navInsetModifier),
                contentAlignment = Alignment.Center,
            ) {
                DetailActionItemsRow(
                    actions = actions,
                    floating = false,
                    modifier = Modifier
                        .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                        .fillMaxWidth()
                        .height(NavBarHeight)
                        .padding(horizontal = Spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun DetailActionItemsRow(
    actions: List<DetailBottomAction>,
    floating: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        actions.forEach { action ->
            DetailBottomActionItem(action = action, floating = floating, modifier = Modifier.weight(1f))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DetailBottomActionItem(
    action: DetailBottomAction,
    floating: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val colorStyle = LocalColorStyleEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "detailActionPressScale",
    )
    val accentTint = resolveAccent(
        if (action.accent == Color.Unspecified) colorScheme.primary else action.accent,
    )
    val activeBase = action.activeIconTint ?: accentTint
    val activeBgTarget = when {
        !action.active -> Color.Transparent
        colorStyle || action.activeIconTint != null -> activeBase.copy(alpha = 0.16f)
        else -> colorScheme.secondaryContainer
    }
    val activeBg by animateColorAsState(
        targetValue = activeBgTarget,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "detailActionBg",
    )
    val iconTint = when {
        !action.enabled -> colorScheme.onSurfaceVariant
        action.active -> action.activeIconTint ?: if (colorStyle) accentTint else colorScheme.onSecondaryContainer
        colorStyle -> accentTint
        else -> colorScheme.onSurfaceVariant
    }
    val labelTint = when {
        !action.enabled -> colorScheme.onSurfaceVariant
        action.active -> when {
            colorStyle || action.activeIconTint != null -> activeBase
            floating -> colorScheme.onSecondaryContainer
            else -> colorScheme.onSurface
        }
        else -> colorScheme.onSurfaceVariant
    }

    val longClickHint = if (action.onLongClick != null) {
        stringResource(Res.string.detail_long_press_hint)
    } else {
        null
    }
    val clickModifier = if (action.onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = action.enabled,
            role = Role.Button,
            onClick = action.onClick,
            onLongClick = action.onLongClick,
            onLongClickLabel = longClickHint,
        )
    } else {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = action.enabled,
            role = Role.Button,
            onClick = action.onClick,
        )
    }

    val tourModifier = action.tourTarget?.let { target ->
        Modifier.appTourTarget(
            target = target,
            shape = RevealShape.RoundRect(16.dp),
            padding = PaddingValues(4.dp),
        )
    } ?: Modifier

    Column(
        modifier = modifier
            .fillMaxHeight()
            .then(tourModifier)
            .semantics(mergeDescendants = true) {
                selected = action.active
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(AppShapes.pill)
            .then(if (floating) Modifier.background(activeBg) else Modifier)
            .then(clickModifier)
            .alpha(if (action.enabled) 1f else 0.42f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (floating) {
            Icon(
                imageVector = action.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = action.iconModifier.size(DetailActionIconSize),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(width = DockedPillWidth, height = DockedPillHeight)
                    .clip(AppShapes.pill)
                    .background(activeBg),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = action.iconModifier.size(DetailActionIconSize),
                )
            }
        }
        Text(
            text = action.label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (action.active) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = labelTint,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = Spacing.xxs),
        )
    }
}

private val DetailActionIconSize = 21.dp
private val DockedPillWidth = 52.dp
private val DockedPillHeight = 30.dp
