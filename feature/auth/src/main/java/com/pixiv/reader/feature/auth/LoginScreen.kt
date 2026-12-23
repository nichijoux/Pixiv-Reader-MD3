package com.pixiv.reader.feature.auth

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.pixiv.api.model.User

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable) return drawable.bitmap
    val size = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight).coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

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
    val error = (uiState as? AuthUiState.Error)?.message
    LoginLayout(
        appIcon = remember(appIcon) { appIcon?.let { BitmapPainter(it.asImageBitmap()) } },
        isLoading = uiState is AuthUiState.Loading,
        errorText = error?.let { stringResource(it.res, *it.args.toTypedArray()) },
        savedAccounts = savedAccounts.map { it.id to it.name.orEmpty() },
        onNetwork = onNetwork,
        onClose = onClose,
        onSwitch = onSwitch,
        onToken = onToken,
        onLogin = onLogin,
        onRegister = onRegister,
        onDismissError = onDismissError,
    )
}
