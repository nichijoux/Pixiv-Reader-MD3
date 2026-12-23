package com.pixiv.reader.core.ui.component.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

data class LoginLabels(
    val tagline: String,
    val dismissError: String,
    val login: String,
    val register: String,
    val token: String,
    val network: String,
    val cancel: String,
    val terms: String,
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginLayout(
    labels: LoginLabels,
    appIcon: Painter?,
    isLoading: Boolean,
    errorText: String?,
    savedAccounts: List<Pair<Long, String>>,
    onNetwork: () -> Unit,
    onClose: (() -> Unit)?,
    onSwitch: (Long) -> Unit,
    onOpenToken: () -> Unit,
    onLogin: () -> Unit,
    onRegister: () -> Unit,
    onDismissError: () -> Unit,
    warning: String? = null,
) {
    val haptic = rememberHapticCue()
    val loginInteraction = remember { MutableInteractionSource() }
    val registerInteraction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        color = colorScheme.surface,
        modifier = Modifier.fillMaxSize(),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.xl, vertical = Spacing.xl),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .size(100.dp)
                        .background(
                            color = colorScheme.primaryContainer,
                            shape = MaterialShapes.Cookie12Sided.toShape(),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (appIcon != null) {
                        Image(
                            painter = appIcon,
                            contentDescription = null,
                            modifier = Modifier
                                .size(60.dp)
                                .clip(AppShapes.large),
                        )
                    } else {
                        Text(
                            text = "P",
                            style = MaterialTheme.typography.displaySmall,
                            fontWeight = FontWeight.Bold,
                            color = colorScheme.onPrimaryContainer,
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.xl))

                Text(
                    text = "Pixiv Reader",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                )
                Spacer(Modifier.height(Spacing.sm))
                Text(
                    text = labels.tagline,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(32.dp))

                AnimatedVisibility(
                    visible = errorText != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    if (errorText != null) {
                        Surface(
                            shape = AppShapes.large,
                            color = colorScheme.errorContainer,
                            border = BorderStroke(0.5.dp, colorScheme.error.copy(alpha = 0.25f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = Spacing.lg),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.mdPlus, vertical = Spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = colorScheme.onErrorContainer,
                                    modifier = Modifier.size(Sizes.s20),
                                )
                                Text(
                                    text = errorText,
                                    color = colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onDismissError,
                                    shape = AppShapes.pill,
                                ) {
                                    Text(
                                        text = labels.dismissError,
                                        color = colorScheme.onErrorContainer,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onLogin()
                    },
                    enabled = !isLoading,
                    interactionSource = loginInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .pressScale(loginInteraction),
                    shape = AppShapes.pill,
                ) {
                    if (isLoading) {
                        LoadingIndicator(
                            modifier = Modifier.size(Sizes.s24),
                            color = colorScheme.onPrimary,
                        )
                    } else {
                        Text(
                            text = labels.login,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Spacer(Modifier.height(Spacing.md))

                OutlinedButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onRegister()
                    },
                    enabled = !isLoading,
                    interactionSource = registerInteraction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .pressScale(registerInteraction),
                    shape = AppShapes.pill,
                ) {
                    Text(labels.register)
                }

                savedAccounts.forEach { (id, label) ->
                    TextButton(enabled = !isLoading, onClick = { onSwitch(id) }) {
                        Text(label)
                    }
                }
                TextButton(enabled = !isLoading, onClick = onOpenToken) {
                    Text(labels.token)
                }
                TextButton(enabled = !isLoading, onClick = onNetwork) {
                    Text(labels.network)
                }
                if (warning != null) {
                    Text(warning, style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.error, textAlign = TextAlign.Center)
                }
                if (onClose != null) {
                    TextButton(onClick = onClose) { Text(labels.cancel) }
                }

                Spacer(Modifier.height(Spacing.xl))

                Text(
                    text = labels.terms,
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
