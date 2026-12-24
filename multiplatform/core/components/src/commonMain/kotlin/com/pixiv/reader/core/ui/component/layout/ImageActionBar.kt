package com.pixiv.reader.core.ui.component.layout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*
import kotlin.math.roundToInt

/** 图像查看器共用深色遮罩。宿主控制显隐与翻页，翻页面板始终在操作栏上方。 */
@Composable
fun ImageActionBar(
    pageIndicator: String,
    showProgress: Boolean,
    expanded: Boolean,
    progressDescription: String,
    onToggleProgress: () -> Unit,
    actions: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    progressPanel: @Composable () -> Unit,
) {
    if (actions == null && !showProgress) return
    val floating = floatingDetailActionsEnabled
    val outline = Color.White.copy(alpha = 0.14f)
    val insets = Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets)
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        if (floating) {
            // 面板展开时遮罩保持等高，避免图片亮度突变。
            Box(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f))))
                    .then(insets)
                    .height(116.dp),
            )
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (showProgress) {
                ExpandableBottomPanel(
                    expanded = expanded,
                    anchorPivotX = if (actions == null) 0.5f else 0.8f,
                    modifier = Modifier.padding(horizontal = FloatingNavHorizontalMargin)
                        .widthIn(max = 312.dp).fillMaxWidth().padding(bottom = Spacing.smPlus),
                    content = progressPanel,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth()
                    .then(if (floating) Modifier else Modifier.background(ImageScrim))
                    .then(insets)
                    .padding(horizontal = FloatingNavHorizontalMargin)
                    .padding(bottom = if (floating) FloatingNavBottomMargin else 0.dp)
                    .height(if (floating) FloatingNavBarHeight else NavBarHeight),
                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (actions != null) {
                    Surface(
                        modifier = Modifier.weight(1f, fill = false).height(FloatingNavBarHeight),
                        shape = if (floating) AppShapes.pill else RectangleShape,
                        color = if (floating) ImageScrim else Color.Transparent,
                        contentColor = Color.White,
                        border = if (floating) BorderStroke(0.5.dp, outline) else null,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) { actions() }
                    }
                }
                if (showProgress) {
                    ExpandablePanelTriggerButton(
                        expanded = expanded,
                        onClick = onToggleProgress,
                        contentDescription = progressDescription,
                        containerColor = if (floating) ImageScrim else Color.Transparent,
                        expandedContainerColor = if (floating) Color(0xD92C2C32) else Color.White.copy(alpha = 0.14f),
                        contentColor = Color.White,
                        borderColor = if (floating) outline else Color.Transparent,
                        expandedBorderColor = Color.White.copy(alpha = 0.28f),
                        size = FloatingNavBarHeight,
                        shadowElevation = 0.dp,
                        collapsedContent = {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Filled.LinearScale, null, tint = Color.White, modifier = Modifier.size(20.dp))
                                Text(
                                    pageIndicator,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = Color.White,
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

@Composable
fun ImagePageSlider(
    currentPage: Int,
    pageCount: Int,
    pageIndicator: String,
    label: String,
    enabled: Boolean,
    onJump: (Int) -> Unit,
) {
    if (pageCount < 2) return
    val haptic = rememberHapticCue()
    Surface(shape = AppShapes.large, color = ImageScrim, contentColor = Color.White) {
        Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
            Text(pageIndicator, style = MaterialTheme.typography.labelLarge)
            Slider(
                value = currentPage.toFloat(),
                onValueChange = {
                    val target = it.roundToInt()
                    if (target != currentPage) haptic(PixivHaptics.HapticCue.SELECT)
                    onJump(target)
                },
                valueRange = 0f..(pageCount - 1).toFloat(),
                steps = pageCount - 2,
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.28f),
                ),
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

@Composable
fun OfflineImageActions(page: Int, total: Int, onOpenOnline: () -> Unit, partialNotice: String? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f, fill = false).padding(start = Spacing.sm),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                stringResource(Res.string.offline_image_page, page, total),
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (partialNotice != null) {
                Text(partialNotice, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        TextButton(onClick = onOpenOnline) {
            Text(stringResource(Res.string.offline_image_online_detail), color = Color.White)
        }
    }
}
