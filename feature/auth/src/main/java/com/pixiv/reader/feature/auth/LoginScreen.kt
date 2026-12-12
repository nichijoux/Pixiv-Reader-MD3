package com.pixiv.reader.feature.auth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.pixiv.api.model.User
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable) return drawable.bitmap
    val size = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight).coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LoginScreen(
    onNetwork: () -> Unit,
    onClose: (() -> Unit)?,
    savedAccounts: List<User>,
    onSwitch: (Long) -> Unit,
    onToken: (String) -> Unit,
    uiState: AuthUiState,
    onLogin: () -> Unit,
    onRegister: () -> Unit,
    onDismissError: () -> Unit,
) {
    val context = LocalContext.current
    val appIcon = remember(context) {
        runCatching {
            drawableToBitmap(context.packageManager.getApplicationIcon(context.packageName))
        }.getOrNull()
    }
    val haptic = rememberHapticCue()
    val loginInteraction = remember { MutableInteractionSource() }
    val registerInteraction = remember { MutableInteractionSource() }
    val colorScheme = MaterialTheme.colorScheme
    val isLoading = uiState is AuthUiState.Loading
    var showToken by remember { mutableStateOf(false) }
    if (showToken) {
        var token by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showToken = false },
            title = { Text(stringResource(R.string.auth_token_title)) },
            text = {
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    label = { Text(stringResource(R.string.auth_token_label)) },
                    supportingText = { Text(stringResource(R.string.auth_token_hint)) },
                )
            },
            dismissButton = {
                TextButton(onClick = { showToken = false }) { Text(stringResource(R.string.auth_cancel)) }
            },
            confirmButton = {
                Button(enabled = token.isNotBlank() && !isLoading, onClick = {
                    onToken(token.trim())
                    showToken = false
                }) { Text(stringResource(R.string.auth_login_button)) }
            },
        )
    }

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
                            bitmap = appIcon.asImageBitmap(),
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
                    text = stringResource(R.string.auth_tagline),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )

                Spacer(Modifier.height(32.dp))

                AnimatedVisibility(
                    visible = uiState is AuthUiState.Error,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    val errorState = uiState as? AuthUiState.Error
                    if (errorState != null) {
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
                                    text = stringResource(
                                        errorState.message.res,
                                        *errorState.message.args.toTypedArray(),
                                    ),
                                    color = colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = onDismissError,
                                    shape = AppShapes.pill,
                                ) {
                                    Text(
                                        text = stringResource(R.string.auth_got_it),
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
                            text = stringResource(R.string.auth_login_button),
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
                    Text(stringResource(R.string.auth_register_button))
                }

                savedAccounts.forEach { user ->
                    TextButton(enabled = !isLoading, onClick = { onSwitch(user.id) }) {
                        Text(stringResource(R.string.auth_resume, user.name.orEmpty(), user.id.toString()))
                    }
                }
                TextButton(enabled = !isLoading, onClick = { showToken = true }) {
                    Text(stringResource(R.string.auth_token_title))
                }
                TextButton(enabled = !isLoading, onClick = onNetwork) {
                    Text(stringResource(R.string.auth_network))
                }
                if (onClose != null) {
                    TextButton(onClick = onClose) { Text(stringResource(R.string.auth_cancel)) }
                }

                Spacer(Modifier.height(Spacing.xl))

                Text(
                    text = stringResource(R.string.auth_terms_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
