package com.pixiv.reader.core.ui.theme

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.pixiv.reader.core.ui.component.detail.ReverseSearchMenuItems
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.shared.design.LocalArtworkImage
import com.pixiv.reader.shared.design.LocalReverseSearchMenu

private data class SystemBars(val darkIcons: Boolean, val visible: Boolean?)

private val LocalSystemBars = staticCompositionLocalOf<MutableList<State<SystemBars>>?> { null }

// 换章和路由过渡期间新旧页面会同时存在，旧页面退出只能移除自己的覆盖。
@Composable
fun SystemBarsHost(defaultDarkIcons: Boolean, content: @Composable () -> Unit) {
    val overrides = remember { mutableStateListOf<State<SystemBars>>() }
    val current = overrides.lastOrNull()?.value
    val darkIcons = current?.darkIcons ?: defaultDarkIcons
    val visible = current?.visible
    val window = LocalActivity.current?.window
    val controller = remember(window) { window?.let { WindowCompat.getInsetsController(it, it.decorView) } }
    LaunchedEffect(controller, darkIcons, isSystemInDarkTheme()) {
        if (controller == null) return@LaunchedEffect
        controller.isAppearanceLightStatusBars = darkIcons
        controller.isAppearanceLightNavigationBars = darkIcons
    }
    if (controller != null && visible != null) {
        DisposableEffect(controller) {
            val previous = controller.systemBarsBehavior
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            onDispose {
                controller.systemBarsBehavior = previous
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        LaunchedEffect(controller, visible) {
            if (visible) controller.show(WindowInsetsCompat.Type.systemBars())
            else controller.hide(WindowInsetsCompat.Type.systemBars())
        }
    }
    CompositionLocalProvider(LocalSystemBars provides overrides, content = content)
}

@Composable
fun SystemBarsEffect(darkIcons: Boolean, visible: Boolean? = null) {
    val overrides = LocalSystemBars.current ?: return
    val current = rememberUpdatedState(SystemBars(darkIcons, visible))
    DisposableEffect(overrides) {
        overrides.add(current)
        onDispose { overrides.remove(current) }
    }
}

@Composable
fun PixivReaderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme: ColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColors
        else -> LightColors
    }
    CompositionLocalProvider(
        LocalArtworkImage provides { url, description, modifier, scale, progress ->
            PixivImage(
                url = url, contentDescription = description, modifier = modifier,
                contentScale = scale, showProgress = progress,
            )
        },
        LocalReverseSearchMenu provides { url, dismiss, enabled ->
            ReverseSearchMenuItems(url, dismiss, enabled)
        },
    ) {
        PixivTheme(darkTheme, colorScheme = colorScheme, content = content)
    }
}
