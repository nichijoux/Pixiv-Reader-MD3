package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        ContainedLoadingIndicator()
    }
}

@Composable
private fun StateIllustration(icon: ImageVector, accent: Color = Color.Unspecified) {
    // 组合期捕获动效规格：Animatable.animateTo 不在组合上下文
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        alpha.animateTo(1f, animationSpec = fadeSpec)
    }
    Box(
        modifier = Modifier
            .padding(bottom = Spacing.md)
            .graphicsLayer { this.alpha = alpha.value },
        contentAlignment = Alignment.Center,
    ) {
        if (accent == Color.Unspecified) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(48.dp),
            )
        } else {
            AccentIconBadge(
                icon = icon,
                accent = accent,
                size = 64.dp,
                cornerRadius = 16.dp,
                iconSize = 32.dp,
            )
        }
    }
}

@Composable
private fun resolveFriendlyError(raw: String?, isOnline: Boolean): String {
    if (!isOnline) return stringResource(Res.string.error_offline_hint)
    val msg = raw?.trim().orEmpty()
    if (msg.isEmpty()) return stringResource(Res.string.load_failed)
    val lower = msg.lowercase()
    return when {
        "unable to resolve host" in lower || "failed to connect" in lower || "network is unreachable" in lower ->
            stringResource(Res.string.error_network_unreachable)
        "timeout" in lower || "timed out" in lower ->
            stringResource(Res.string.error_network_timeout)
        "http 401" in lower || "invalid_grant" in lower ->
            stringResource(Res.string.error_auth_expired)
        "http 403" in lower ->
            stringResource(Res.string.error_forbidden)
        "http 404" in lower ->
            stringResource(Res.string.error_not_found)
        "http 429" in lower || "rate limit" in lower ->
            stringResource(Res.string.error_rate_limited)
        else -> msg
    }
}

@Composable
fun ErrorBox(
    message: String?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
) {
    val isOnline = LocalIsOnline.current
    val openDownloads = LocalOpenDownloads.current
    val text = resolveFriendlyError(message, isOnline)
    val altLabel = secondaryActionLabel ?: if (!isOnline && openDownloads != null) {
        stringResource(Res.string.offline_open_downloads)
    } else {
        null
    }
    val altAction = onSecondaryAction ?: if (!isOnline) openDownloads else null

    Column(
        modifier = modifier.fillMaxSize().padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StateIllustration(Icons.Outlined.CloudOff, accent = SettingAccentOrange)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Row(
            modifier = Modifier.padding(top = Spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(onClick = onRetry) {
                Icon(Icons.Filled.Refresh, contentDescription = null)
                Text(stringResource(Res.string.retry), modifier = Modifier.padding(start = Spacing.xsPlus))
            }
            if (altLabel != null && altAction != null) {
                OutlinedButton(onClick = altAction) {
                    Icon(Icons.Outlined.DownloadDone, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(altLabel, modifier = Modifier.padding(start = Spacing.xsPlus))
                }
            }
        }
    }
}

@Composable
fun EmptyBox(
    text: String,
    modifier: Modifier = Modifier,
    accent: Color = Color.Unspecified,
    icon: ImageVector = Icons.Outlined.Inbox,
    hint: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(Spacing.xl),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StateIllustration(icon, accent = accent)
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (!hint.isNullOrBlank()) {
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Spacing.xs),
            )
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            FilledTonalButton(
                onClick = onAction,
                modifier = Modifier.padding(top = Spacing.lg),
            ) {
                Text(actionLabel)
            }
        }
    }
}
