package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Copyright
import androidx.compose.material.icons.filled.GppMaybe
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class DisclaimerMode {
    REQUIRED,
    READ_ONLY,
}

private data class DisclaimerSection(
    val icon: ImageVector,
    val accent: Color,
    val titleRes: UiStringId,
    val bodyResList: List<UiStringId>,
    val bulletResList: List<UiStringId> = emptyList(),
)

private val DISCLAIMER_SECTIONS = listOf(
    DisclaimerSection(
        icon = Icons.Filled.Info,
        accent = SettingAccentBlue,
        titleRes = Res.string.disclaimer_unofficial_title,
        bodyResList = listOf(Res.string.disclaimer_unofficial_body),
    ),
    DisclaimerSection(
        icon = Icons.Filled.GppMaybe,
        accent = SettingAccentAmber,
        titleRes = Res.string.disclaimer_account_title,
        bodyResList = listOf(
            Res.string.disclaimer_account_body_1,
            Res.string.disclaimer_account_body_2,
        ),
    ),
    DisclaimerSection(
        icon = Icons.Filled.Copyright,
        accent = SettingAccentViolet,
        titleRes = Res.string.disclaimer_copyright_title,
        bodyResList = listOf(
            Res.string.disclaimer_copyright_body_1,
            Res.string.disclaimer_copyright_body_2,
            Res.string.disclaimer_copyright_body_3,
        ),
    ),
    DisclaimerSection(
        icon = Icons.Filled.PrivacyTip,
        accent = SettingAccentGreen,
        titleRes = Res.string.disclaimer_privacy_title,
        bodyResList = listOf(
            Res.string.disclaimer_privacy_body_1,
            Res.string.disclaimer_privacy_body_2,
        ),
        bulletResList = listOf(
            Res.string.disclaimer_service_proxy,
            Res.string.disclaimer_service_saucenao,
            Res.string.disclaimer_service_translation,
            Res.string.disclaimer_service_update,
        ),
    ),
)

/**
 * 第三方客户端免责声明与使用须知页：
 * - [DisclaimerMode.REQUIRED] 用于冷启动门控，勾选已知晓后方可同意继续，返回键等同拒绝；
 * - [DisclaimerMode.READ_ONLY] 用于「我的 → 关于与更新」随时查阅。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun DisclaimerScreen(
    mode: DisclaimerMode,
    modifier: Modifier = Modifier,
    saving: Boolean = false,
    errorMessage: String? = null,
    onAccept: () -> Unit = {},
    onDecline: () -> Unit = {},
    onBack: () -> Unit = {},
) {
    val haptic = rememberHapticCue()
    var acknowledged by rememberSaveable { mutableStateOf(false) }

    if (mode == DisclaimerMode.REQUIRED) {
        BackHandler(enabled = !saving) {
            onDecline()
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (mode == DisclaimerMode.READ_ONLY) {
                BackTopAppBar(
                    title = stringResource(Res.string.disclaimer_title),
                    onBack = onBack,
                )
            }
        },
        bottomBar = {
            if (mode == DisclaimerMode.REQUIRED) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                        )
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = MAX_CONTENT_WIDTH_DP.dp)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                if (!errorMessage.isNullOrBlank()) {
                                    Text(
                                        text = errorMessage,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(AppShapes.card)
                                        .clickable(
                                            enabled = !saving,
                                            role = Role.Checkbox,
                                            onClick = {
                                                haptic(PixivHaptics.HapticCue.TOGGLE)
                                                acknowledged = !acknowledged
                                            },
                                        )
                                        .padding(vertical = Spacing.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = acknowledged,
                                        onCheckedChange = null,
                                        enabled = !saving,
                                    )
                                    Spacer(Modifier.width(Spacing.sm))
                                    Text(
                                        text = stringResource(Res.string.disclaimer_acknowledge),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                val acceptInteraction = remember { MutableInteractionSource() }
                                Button(
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        onAccept()
                                    },
                                    enabled = acknowledged && !saving,
                                    interactionSource = acceptInteraction,
                                    shape = AppShapes.pill,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .pressScale(acceptInteraction),
                                ) {
                                    if (saving) {
                                        LoadingIndicator(
                                            modifier = Modifier.size(Sizes.s20),
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Spacer(Modifier.width(Spacing.sm))
                                    }
                                    Text(
                                        text = stringResource(Res.string.disclaimer_accept),
                                        style = MaterialTheme.typography.labelLarge,
                                    )
                                }
                                TextButton(
                                    onClick = {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        onDecline()
                                    },
                                    enabled = !saving,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.disclaimer_decline),
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        AdaptiveContentBox(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .then(if (mode == DisclaimerMode.REQUIRED) Modifier.statusBarsPadding() else Modifier)
                    .then(if (mode == DisclaimerMode.READ_ONLY) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                if (mode == DisclaimerMode.REQUIRED) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        modifier = Modifier.padding(top = Spacing.sm, bottom = Spacing.xs),
                    ) {
                        AccentIconBadge(
                            icon = Icons.Filled.Shield,
                            accent = SettingAccentPink,
                            size = Sizes.s48,
                            cornerRadius = 14.dp,
                            iconSize = Sizes.s24,
                        )
                        Text(
                            text = stringResource(Res.string.disclaimer_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(Res.string.disclaimer_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    Text(
                        text = stringResource(Res.string.disclaimer_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                DISCLAIMER_SECTIONS.forEach { section ->
                    DisclaimerSectionCard(section)
                }

                Text(
                    text = stringResource(Res.string.disclaimer_footer_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                )
            }
        }
    }
}

@Composable
private fun DisclaimerSectionCard(section: DisclaimerSection) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.cardLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            AccentIconBadge(
                icon = section.icon,
                accent = section.accent,
                size = Sizes.s36,
                cornerRadius = 10.dp,
                iconSize = Sizes.s18,
            )
            Text(
                text = stringResource(section.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
        section.bodyResList.forEach { bodyRes ->
            Text(
                text = stringResource(bodyRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (section.bulletResList.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                modifier = Modifier.padding(top = Spacing.xs),
            ) {
                section.bulletResList.forEach { bulletRes ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .clip(AppShapes.pill)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)),
                        )
                        Text(
                            text = stringResource(bulletRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}
