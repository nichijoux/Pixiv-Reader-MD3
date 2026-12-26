package com.pixiv.reader.feature.reader.ui

import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.SystemBarsEffect
import com.pixiv.reader.feature.reader.state.ReaderLoadState
import com.pixiv.reader.feature.reader.state.ReaderViewModel
import com.pixiv.reader.feature.reader.state.rememberReaderFontFamily
import java.io.File

private class ReaderBrightness(val original: Float) {
    val levels = linkedMapOf<Any, Float>()
}

// 切章过渡期间两个阅读器共享窗口，最后退出时才恢复原始亮度。
private val readerBrightness = java.util.WeakHashMap<android.view.Window, ReaderBrightness>()

@Composable
internal fun ReaderBrightnessEffect(level: Float) {
    // 手动亮度上限为 0.99，1.0 保留给系统自动亮度。
    val window = LocalActivity.current?.window
    val owner = remember { Any() }
    if (window != null) {
        fun applyBrightness(value: Float) {
            if (window.attributes.screenBrightness != value) {
                window.attributes = window.attributes.apply { screenBrightness = value }
            }
        }
        DisposableEffect(window) {
            val state = readerBrightness.getOrPut(window) { ReaderBrightness(window.attributes.screenBrightness) }
            state.levels[owner] = state.original
            onDispose {
                state.levels.remove(owner)
                applyBrightness(state.levels.values.lastOrNull() ?: state.original)
                if (state.levels.isEmpty()) readerBrightness.remove(window)
            }
        }
        SideEffect {
            val state = readerBrightness.getValue(window)
            state.levels[owner] = if (level >= 1f) WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                else level.coerceIn(0.05f, 1f)
            applyBrightness(state.levels.values.last())
        }
    }
}

@Composable
fun ReaderRoute(
    novelId: Long? = null,
    onBack: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenImage: (String) -> Unit = {},
    toEnd: Boolean = false,
    onOpenNovelToEnd: (Long) -> Unit = onOpenNovel,
    onOpenNovelDetail: ((Long) -> Unit)? = null,
    viewModel: ReaderViewModel = hiltViewModel(),
) {
    val session = viewModel.session
    val state by session.state.collectAsStateWithLifecycle()
    val stored by session.prefs.collectAsStateWithLifecycle()
    val customFont = remember(stored.customFontPath) {
        stored.customFontPath.takeIf { it.isNotBlank() }?.let {
            val file = File(it)
            runCatching { if (file.isFile) FontFamily(Font(file)) else null }.getOrNull()
        }
    }
    val prefs = remember(stored, customFont) { stored.forDisplay(customFont != null) }
    val gestureHintComplete by viewModel.gestureHintComplete.collectAsStateWithLifecycle()

    val initialWatch by session.watched.collectAsStateWithLifecycle()
    val actions = viewModel.controls.reading(
        session.onlineWork((state as? ReaderLoadState.Ready)?.book), initialWatch,
        { viewModel.defaultPrivate }, session::online,
    )
    val effectiveTheme = prefs.effectiveTheme(isSystemInDarkTheme())
    val notificationHostState = rememberNotificationHostState()
    LaunchedEffect(session, toEnd) { session.load(toEnd) }

    val fontPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> uri?.let(viewModel::importCustomFont) }

    UiMessageEffect(viewModel.message, notificationHostState)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(viewModel, lifecycle) {
        // 后台被回收不一定执行 onDispose；先提交仍在防抖窗口内的本地阅读位置。
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                session.translation.stop()
                if (session.offline) session.flush()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            session.translation.stop()
            session.flush()
        }
    }

    SystemBarsEffect(darkIcons = effectiveTheme == ReaderThemeMode.DAY || effectiveTheme == ReaderThemeMode.PAPER)
    ReaderBrightnessEffect(prefs.brightness)

    ReaderSurface(
        session = session,
        prefs = prefs,
        family = rememberReaderFontFamily(prefs.fontFamily, customFont),
        systemLanguage = LocalConfiguration.current.locales[0].language,
        bookmarked = actions.bookmarked,
        watched = actions.watching,
        showHints = !gestureHintComplete,
        onDismissHint = viewModel::dismissGestureHint,
        onBack = onBack,
        onOpenChapter = { entry, atEnd ->
            if (atEnd) onOpenNovelToEnd(entry.novelId) else onOpenNovel(entry.novelId)
        },
        onOpenImage = onOpenImage,
        onOpenDetail = if (state is ReaderLoadState.Ready && novelId != null && novelId > 0L && onOpenNovelDetail != null) {
            { onOpenNovelDetail(novelId) }
        } else null,
        onBookmark = actions.bookmark,
        onWatch = actions.watch,
        onImportFont = { fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/octet-stream")) },
        onClearFont = viewModel::clearCustomFont,
        onLayoutFailure = { Log.w("ReaderPaginator", "排版失败", it) },
        errorText = { cause ->
            val message = viewModel.loadError(cause)
            stringResource(message.res, *message.args.toTypedArray())
        },
    ) { controlsVisible, showGestureHint ->
        val notificationBottomPadding by animateDpAsState(
            targetValue = when {
                controlsVisible -> READER_BAR_HEIGHT + Spacing.lg
                showGestureHint -> 160.dp
                else -> Spacing.md
            },
            animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
            label = "readerNotificationPadding",
        )
        NotificationHost(
            state = notificationHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = notificationBottomPadding.coerceAtLeast(0.dp)),
        )
    }
}
