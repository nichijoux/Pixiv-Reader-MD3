package com.pixiv.reader.core.ui.component.layout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Stable
class BottomBarPanelState {
    var expanded by mutableStateOf(false)
        private set

    fun toggle(available: Boolean) {
        if (available) expanded = !expanded
    }

    fun dismiss() {
        expanded = false
    }

    internal fun updateAvailability(available: Boolean) {
        if (!available) dismiss()
    }
}

@Composable
internal fun rememberBottomBarPanelState(context: Any?, available: Boolean): BottomBarPanelState {
    val state = remember(context) { BottomBarPanelState() }
    SideEffect { state.updateAvailability(available) }
    return state
}

@Composable
internal fun bottomBarHeightPx(height: Dp): Float {
    val density = LocalDensity.current
    val bottomInset = NavigationBarDefaults.windowInsets.getBottom(density)
    return with(density) { height.toPx() } + bottomInset
}

@Composable
internal fun BottomBarPanelOverlay(
    action: BottomBarPanelAction,
    panelState: BottomBarPanelState,
    enabled: Boolean,
    anchorEndInset: Dp,
    bottomPadding: Dp,
    modifier: Modifier = Modifier,
) {
    val expanded = enabled && panelState.expanded
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.widthIn(max = 320.dp).fillMaxWidth()) {
        ExpandableBottomPanel(
            expanded = expanded,
            anchorPivotX = 1f - anchorEndInset / maxWidth.coerceAtLeast(1.dp),
            modifier = Modifier.fillMaxWidth().padding(bottom = bottomPadding),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = scheme.surfaceContainerHigh,
                shape = AppShapes.large,
                shadowElevation = 6.dp,
                border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
            ) {
                action.content(expanded, panelState::dismiss)
            }
        }
    }
}

@Composable
internal fun FloatingBarSurface(modifier: Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = AppShapes.pill,
        color = scheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
        border = BorderStroke(0.5.dp, scheme.outlineVariant.copy(alpha = 0.45f)),
        content = content,
    )
}

@Composable
internal fun FloatingBottomBar(
    action: BottomBarPanelAction?,
    panelState: BottomBarPanelState,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    navInsetModifier: Modifier = Modifier,
    maxWidth: Dp = FloatingNavMaxWidth,
    barContent: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val outline = scheme.outlineVariant.copy(alpha = 0.45f)
    val expanded = enabled && panelState.expanded
    Box(
        modifier = modifier.fillMaxWidth()
            .then(navInsetModifier)
            .padding(horizontal = FloatingNavHorizontalMargin)
            .padding(bottom = FloatingNavBottomMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.widthIn(max = maxWidth).fillMaxWidth()) {
            if (action != null) {
                BottomBarPanelOverlay(
                    action = action,
                    panelState = panelState,
                    enabled = enabled,
                    anchorEndInset = FloatingNavBarHeight / 2,
                    bottomPadding = FloatingNavBarHeight + Spacing.smPlus,
                    modifier = Modifier.align(Alignment.BottomEnd),
                )
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FloatingBarSurface(Modifier.weight(1f).height(FloatingNavBarHeight), barContent)
                if (action != null) {
                    val label = stringResource(action.labelRes)
                    ExpandablePanelTriggerButton(
                        expanded = expanded,
                        onClick = { panelState.toggle(enabled) },
                        contentDescription = stringResource(
                            if (expanded) Res.string.nav_collapse_action_panel else Res.string.nav_expand_action_panel,
                            label,
                        ),
                        containerColor = scheme.surfaceContainerHigh,
                        expandedContainerColor = scheme.secondaryContainer,
                        contentColor = if (expanded) scheme.onSecondaryContainer else scheme.onSurface,
                        borderColor = outline,
                        expandedBorderColor = scheme.outlineVariant,
                        size = FloatingNavBarHeight,
                        enabled = enabled,
                        collapsedContent = { Icon(action.icon, null, Modifier.size(24.dp), tint = scheme.onSurface) },
                    )
                }
            }
        }
    }
}
