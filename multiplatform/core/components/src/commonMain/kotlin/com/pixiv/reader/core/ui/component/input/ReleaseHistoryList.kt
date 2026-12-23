package com.pixiv.reader.core.ui.component.input

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.network.update.AppUpdateVersion
import com.pixiv.reader.core.network.update.ReleaseNote
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.text.ChangelogMarkdownText
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun ReleaseHistoryList(
    entries: List<ReleaseNote>,
    modifier: Modifier = Modifier,
    fromVersion: String? = null,
    header: (@Composable () -> Unit)? = null,
) {
    val haptic = rememberHapticCue()
    val motion = MaterialTheme.motionScheme
    val chevronRipple = ripple(bounded = false, color = MaterialTheme.colorScheme.primary)
    key(fromVersion, entries.firstOrNull()?.tag) {
        LazyColumn(modifier = modifier.fillMaxWidth()) {
            if (header != null) item { header() }
            if (fromVersion != null && entries.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(
                            Res.string.update_history_range,
                            fromVersion.trimStart('v', 'V'),
                            entries.first().tag.removePrefix("v"),
                            entries.size,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(vertical = Spacing.xs),
                    )
                    if (AppUpdateVersion.isPrereleaseTag(fromVersion) && entries.any { !it.isPrerelease }) {
                        StableReleaseNotice()
                    }
                }
            }
            itemsIndexed(entries, key = { _, entry -> entry.tag }) { index, entry ->
                val body = entry.notes
                var expanded by rememberSaveable {
                    mutableStateOf(index == 0 && (fromVersion == null || entries.size == 1))
                }
                val interaction = if (body == null) null else remember { MutableInteractionSource() }
                // 整行保留触控热区，按压和焦点反馈只绘制在箭头周围。
                val toggle = if (interaction == null) Modifier else Modifier.clickable(
                    interactionSource = interaction,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = stringResource(
                        if (expanded) Res.string.detail_collapse else Res.string.detail_expand,
                    ),
                ) {
                    haptic(PixivHaptics.HapticCue.TOGGLE)
                    expanded = !expanded
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = Sizes.s48)
                        .then(toggle)
                        .padding(vertical = Spacing.xs),
                ) {
                    Column(Modifier.weight(1f).animateContentSize(motion.fastEffectsSpec())) {
                        Text(
                            text = if (entry.isPrerelease) {
                                entry.tag + " · " + stringResource(Res.string.update_prerelease_badge)
                            } else entry.tag,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (!expanded || body == null) {
                            val preview = if (body == null) {
                                stringResource(Res.string.update_history_missing)
                            } else remember(body) { releaseHeadline(body) }
                            if (preview.isNotEmpty()) {
                                Text(
                                    text = preview,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                    if (interaction != null) {
                        val rotation by animateFloatAsState(
                            targetValue = if (expanded) 180f else 0f,
                            animationSpec = motion.fastEffectsSpec(),
                            label = "releaseChevronRotation",
                        )
                        Icon(
                            imageVector = Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(AppShapes.circle)
                                .indication(interaction, chevronRipple)
                                .graphicsLayer { rotationZ = rotation },
                        )
                    }
                }
                if (body != null) {
                    AnimatedVisibility(
                        visible = expanded,
                        enter = expandVertically(motion.defaultEffectsSpec(), expandFrom = Alignment.Top) +
                            fadeIn(motion.fastEffectsSpec()),
                        exit = shrinkVertically(motion.fastEffectsSpec(), shrinkTowards = Alignment.Top) +
                            fadeOut(motion.fastEffectsSpec()),
                    ) {
                        ChangelogMarkdownText(body, Modifier.padding(bottom = Spacing.sm))
                    }
                }
            }
        }
    }
}

@Composable
fun StableReleaseNotice() {
    Text(
        text = stringResource(Res.string.update_history_rollup),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = Spacing.sm),
    )
}

internal fun releaseHeadline(body: String): String = body.lineSequence()
    .firstOrNull { it.startsWith("- ") }
    ?.removePrefix("- ")
    ?.substringBefore('：')
    ?.replace("**", "")
    ?.replace("`", "")
    ?.trim()
    .orEmpty()
