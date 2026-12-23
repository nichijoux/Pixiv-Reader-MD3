package com.pixiv.reader.app.security

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.app.R
import com.pixiv.reader.core.ui.component.auth.AppLockScreen
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue

/**
 * 全屏应用锁覆盖层：完全遮挡下层内容，自动唤起一次系统生物识别或锁屏密码验证；
 * 用户取消验证后停留在遮罩页，可点击按钮重新认证。
 */
@Composable
internal fun AppLockOverlay(
    onUnlocked: () -> Unit,
    onAuthenticatingChanged: (Boolean) -> Unit,
) {
    val activity = LocalActivity.current
    val title = stringResource(R.string.app_lock_prompt_title)
    val subtitle = stringResource(R.string.app_lock_prompt_subtitle)
    val failedHint = stringResource(R.string.app_lock_auth_failed)
    val haptic = rememberHapticCue()
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var shakeTrigger by remember { mutableIntStateOf(0) }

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

    AppLockScreen(errorMessage, shakeTrigger, onUnlock = ::triggerAuth)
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
        onError(null)
    }
}
