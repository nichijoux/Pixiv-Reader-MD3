package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Creator
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.SwitchAccount
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.card.ProfileHeaderData
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun MeAccountSection(
    accounts: List<Pair<Long, String>>,
    onSwitch: (Long) -> Unit,
    pages: PageActions,
    profile: ProfileHeaderData,
    active: Long?,
    onLogout: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    MeGroupCard {
        // 整行承载点击（UserAvatar 不单独挂 onClick，否则嵌套可点击会双涟漪）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .then(
                    if (active != null) {
                        Modifier
                            .pressScale(interactionSource = interactionSource)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = LocalIndication.current,
                                role = Role.Button,
                                onClick = {
                                    haptic(PixivHaptics.HapticCue.SELECT)
                                    val user = Creator(active, profile.name, profile.avatarUrl)
                                    pages.openWork(Work(active, Kind.USER, user.name, user, user.avatar))
                                },
                            )
                    } else {
                        Modifier
                    },
                )
                .padding(horizontal = Spacing.lg, vertical = Spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            UserAvatar(
                name = profile.name,
                avatarUrl = profile.avatarUrl,
                modifier = Modifier.size(Sizes.s64),
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.lg),
            ) {
                Text(
                    text = profile.name.ifBlank { stringResource(Res.string.not_logged_in) },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val subtitleText = when {
                    !profile.account.isNullOrBlank() -> "@${profile.account}"
                    active != null -> stringResource(Res.string.me_account_view_profile)
                    else -> null
                }
                if (subtitleText != null) {
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.xxs),
                    )
                }
            }
            if (active != null) {
                MeArrowTrailing()
            }
        }
        accounts.forEach { (id, name) ->
            if (id == active) return@forEach
            MeRow(
                icon = Icons.Filled.SwitchAccount,
                title = stringResource(Res.string.me_switch_account, name),
                subtitle = id.toString(),
                accent = SettingAccentBlue,
                trailing = { MeArrowTrailing() },
                onClick = { onSwitch(id) },
            )
        }
        MeRow(
            icon = Icons.Filled.PersonAdd,
            title = stringResource(Res.string.me_add_account),
            subtitle = stringResource(Res.string.me_switch_hint),
            accent = SettingAccentBlue,
            trailing = { MeArrowTrailing() },
            onClick = pages::addAccount,
        )
        MeRow(
            icon = Icons.AutoMirrored.Filled.Logout,
            title = stringResource(Res.string.me_logout),
            subtitle = stringResource(Res.string.me_logout_desc),
            accent = SettingAccentOrange,
            trailing = { MeArrowTrailing() },
            onClick = onLogout,
        )
    }
}
