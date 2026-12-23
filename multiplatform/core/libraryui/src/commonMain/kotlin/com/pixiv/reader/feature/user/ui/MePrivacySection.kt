package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun MePrivacySection(
    hideR18: Boolean,
    hideAi: Boolean,
    appLockEnabled: Boolean,
    privacyScreenEnabled: Boolean,
    onSetHideR18: (Boolean) -> Unit,
    onSetHideAi: (Boolean) -> Unit,
    onSetAppLockEnabled: ((Boolean) -> Unit)?,
    onSetPrivacyScreenEnabled: ((Boolean) -> Unit)?,
    onOpenBlocked: (() -> Unit)? = null,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(
            text = stringResource(Res.string.me_settings_group_filter),
            icon = Icons.Filled.Shield,
            accent = SettingAccentPink,
        )
        MeGroupCard {
            MeSwitchRow(
                icon = Icons.Filled.Shield,
                title = stringResource(Res.string.me_safe_mode_r18),
                subtitle = stringResource(Res.string.me_safe_mode_r18_desc),
                checked = hideR18,
                accent = SettingAccentPink,
                onCheckedChange = onSetHideR18,
            )
            MeSwitchRow(
                icon = Icons.Filled.AutoAwesome,
                title = stringResource(Res.string.me_hide_ai_works),
                subtitle = stringResource(Res.string.me_hide_ai_works_desc),
                checked = hideAi,
                accent = SettingAccentAmber,
                onCheckedChange = onSetHideAi,
            )
            if (onOpenBlocked != null) {
                MeRow(
                    icon = Icons.Filled.Block,
                    title = stringResource(Res.string.me_blocked_title),
                    subtitle = stringResource(Res.string.me_blocked_desc),
                    accent = SettingAccentTeal,
                    trailing = { MeArrowTrailing() },
                    onClick = onOpenBlocked,
                )
            }
        }

        if (onSetAppLockEnabled != null && onSetPrivacyScreenEnabled != null) {
            SectionSpacer()
            SectionTitle(
                text = stringResource(Res.string.me_settings_group_security),
                icon = Icons.Filled.Lock,
                accent = SettingAccentViolet,
            )
            MeGroupCard {
                MeSwitchRow(
                    icon = Icons.Filled.Fingerprint,
                    title = stringResource(Res.string.me_app_lock_title),
                    subtitle = stringResource(Res.string.me_app_lock_desc),
                    checked = appLockEnabled,
                    accent = SettingAccentViolet,
                    onCheckedChange = onSetAppLockEnabled,
                )
                MeSwitchRow(
                    icon = Icons.Filled.VisibilityOff,
                    title = stringResource(Res.string.me_privacy_screen_title),
                    subtitle = stringResource(Res.string.me_privacy_screen_desc),
                    checked = privacyScreenEnabled,
                    accent = SettingAccentPink,
                    onCheckedChange = onSetPrivacyScreenEnabled,
                )
            }
        }
    }
}
