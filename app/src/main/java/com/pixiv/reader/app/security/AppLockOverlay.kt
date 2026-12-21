package com.pixiv.reader.app.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.app.R
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadgeCircle
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * 全屏应用锁覆盖层：完全遮挡下层内容，自动唤起一次系统生物识别或锁屏密码验证；
 * 用户取消验证后停留在遮罩页，可点击按钮重新认证。
 */
@Composable
internal fun AppLockOverlay(
    onUnlocked: () -> Unit,
    onAuthenticatingChanged: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val title = stringResource(R.string.app_lock_prompt_title)
    val subtitle = stringResource(R.string.app_lock_prompt_subtitle)
    val failedHint = stringResource(R.string.app_lock_auth_failed)
    val haptic = rememberHapticCue()
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    val shakeOffsetPx = remember { Animatable(0f) }

    LaunchedEffect(shakeTrigger) {
        if (shakeTrigger == 0) return@LaunchedEffect
        for (target in floatArrayOf(-18f, 16f, -10f, 6f, 0f)) {
            shakeOffsetPx.animateTo(
                targetValue = target,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessHigh,
                ),
            )
        }
    }

    val credentialLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        onAuthenticatingChanged(false)
        if (result.resultCode == Activity.RESULT_OK) {
            errorMessage = null
            haptic(PixivHaptics.HapticCue.SUCCESS)
            onUnlocked()
        } else {
            errorMessage = failedHint
            haptic(PixivHaptics.HapticCue.REJECT)
            shakeTrigger++
        }
    }

    fun triggerAuth() {
        val host = activity ?: return
        errorMessage = null
        onAuthenticatingChanged(true)
        authenticateDevice(
            activity = host,
            title = title,
            subtitle = subtitle,
            launchCredentialIntent = { intent -> credentialLauncher.launch(intent) },
            onSuccess = {
                onAuthenticatingChanged(false)
                haptic(PixivHaptics.HapticCue.SUCCESS)
                onUnlocked()
            },
            onError = { msg ->
                onAuthenticatingChanged(false)
                errorMessage = msg ?: failedHint
                haptic(PixivHaptics.HapticCue.REJECT)
                shakeTrigger++
            },
        )
    }

    LaunchedEffect(Unit) {
        triggerAuth()
    }

    val unlockInteraction = remember { MutableInteractionSource() }

    // 拦截底层点击穿透，避免锁屏期间误触下方页面
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = Spacing.xl)
                .offset { IntOffset(shakeOffsetPx.value.roundToInt(), 0) },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            AccentIconBadgeCircle(
                icon = Icons.Filled.Lock,
                accent = SettingAccentViolet,
                size = 72.dp,
                iconSize = 34.dp,
            )
            Spacer(Modifier.height(Spacing.lg))
            Text(
                text = stringResource(R.string.app_lock_screen_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(Spacing.xs))
            Text(
                text = errorMessage ?: stringResource(R.string.app_lock_screen_desc),
                style = MaterialTheme.typography.bodyMedium,
                color = if (errorMessage != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(Spacing.xl))
            Button(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    triggerAuth()
                },
                interactionSource = unlockInteraction,
                shape = AppShapes.pill,
                modifier = Modifier.pressScale(unlockInteraction),
            ) {
                Icon(
                    imageVector = Icons.Filled.Fingerprint,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.s18),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.app_lock_unlock_button))
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun authenticateDevice(
    activity: Activity,
    title: String,
    subtitle: String,
    launchCredentialIntent: (Intent) -> Unit,
    onSuccess: () -> Unit,
    onError: (String?) -> Unit,
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val builder = BiometricPrompt.Builder(activity)
            .setTitle(title)
            .setSubtitle(subtitle)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
        } else {
            builder.setDeviceCredentialAllowed(true)
        }
        builder.build().authenticate(
            CancellationSignal(),
            activity.mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onSuccess()
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onError(errString?.toString()?.takeIf { it.isNotBlank() })
                }
            },
        )
        return
    }

    val km = activity.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    val intent = km?.createConfirmDeviceCredentialIntent(title, subtitle)
    if (intent != null) {
        launchCredentialIntent(intent)
    } else {
        onSuccess()
    }
}
