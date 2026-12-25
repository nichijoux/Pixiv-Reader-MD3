package com.pixiv.reader.shared.library

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.common.config.detailImage
import com.pixiv.reader.core.common.model.WallpaperEntry
import com.pixiv.reader.core.common.model.chooseWallpaper
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.feature.user.ui.MeDesktopWallpaperSection
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.AppUi
import com.pixiv.reader.shared.design.ArtworkLoader
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.stringResource

private fun now() = Clock.System.now().toEpochMilliseconds()

private val Preferences.wallpaperPeriod: Long
    get() = AutoWallpaperInterval.from(wallpaperInterval).hours * 3_600_000L

private fun Preferences.waitForWallpaper(): Long =
    (wallpaperPeriod - (now() - lastWallpaperTime)).coerceIn(0L, wallpaperPeriod)

/** 仅在当前账号的应用窗口生命周期内有效，不注册系统任务。 */
class WallpaperRotation internal constructor(
    private val app: AppUi,
    private val artwork: ArtworkLoader,
) {
    private val mutex = Mutex()
    val supported get() = artwork.canSetWallpaper

    internal suspend fun apply(automatic: Boolean) = mutex.withLock {
        val uid = app.accounts.state.value.active?.uid ?: return@withLock
        val saved = app.library.preferences.value
        if (!supported || !saved.autoWallpaper) return@withLock
        if (automatic && (saved.waitForWallpaper() > 0 ||
                (saved.wallpaperUnmetered && !app.actions.isUnmetered()))) return@withLock
        val source = when (AutoWallpaperSource.from(saved.wallpaperSource)) {
            AutoWallpaperSource.DAILY_RANKING -> Feed.ILLUST_RANK
            AutoWallpaperSource.RECOMMENDED -> Feed.HOME
            AutoWallpaperSource.MY_BOOKMARKS -> Feed.BOOKMARKS
        }
        val works = app.catalog.fetch(Query(source)).items.ifEmpty {
            if (source == Feed.ILLUST_RANK) emptyList() else app.catalog.fetch(Query(Feed.ILLUST_RANK)).items
        }
        val current = app.library.preferences.value
        val entries = works.mapNotNull { work ->
            if (!work.isImage || !work.allowedBy(current)) return@mapNotNull null
            val url = detailImage(work.pages.firstOrNull(), work.originals.firstOrNull(), true) ?: work.cover ?: return@mapNotNull null
            WallpaperEntry(work.id, url, work.width, work.height, work.creator.id, work.adult, work.kind == Kind.UGOIRA, work.ai)
        }
        val next = checkNotNull(chooseWallpaper(entries, app.actions.portraitDisplay(), current.hideAi,
            current.blockedUsers.toSet(), current.blockedWorks, current.lastWallpaperId))
        currentCoroutineContext().ensureActive()
        if (!current.autoWallpaper || current.wallpaperSource != saved.wallpaperSource ||
            app.accounts.state.value.active?.uid != uid) return@withLock
        artwork.setWallpaper(next.imageUrl)
        app.changePreferences { it.copy(lastWallpaperId = next.id, lastWallpaperTime = now()) }
        if (!automatic) app.message(Res.string.viewer_msg_wallpaper_set)
    }
}

val LocalWallpaperRotation = staticCompositionLocalOf<WallpaperRotation> { error("Missing wallpaper host") }

@Composable
fun rememberWallpaperRotation(app: AppUi, artwork: ArtworkLoader, prefs: Preferences): WallpaperRotation {
    val session by app.accounts.state.collectAsState()
    val rotation = remember(app, artwork) { WallpaperRotation(app, artwork) }
    if (rotation.supported && prefs.autoWallpaper && session.active != null) {
        LaunchedEffect(rotation, session.generation, prefs.wallpaperInterval, prefs.wallpaperSource, prefs.wallpaperUnmetered) {
            while (true) {
                delay(app.library.preferences.value.waitForWallpaper())
                try {
                    rotation.apply(automatic = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // 自动轮换失败时保留上一张壁纸，稍后重试。
                }
                if (app.library.preferences.value.waitForWallpaper() == 0L) delay(15 * 60_000L)
            }
        }
    }
    return rotation
}

@Composable
internal fun WallpaperPreferences(saved: Preferences) {
    val app = LocalApp.current
    val rotation = LocalWallpaperRotation.current
    val session by app.accounts.state.collectAsState()
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun save(update: (Preferences) -> Preferences) {
        app.runTask { app.changePreferences(update) }
    }
    MeDesktopWallpaperSection(
        widgetSource = WidgetSource.DAILY_RANKING,
        widgetShowInfo = false,
        autoWallpaperEnabled = saved.autoWallpaper,
        autoWallpaperSource = AutoWallpaperSource.from(saved.wallpaperSource),
        autoWallpaperTarget = AutoWallpaperTarget.HOME,
        autoWallpaperInterval = AutoWallpaperInterval.from(saved.wallpaperInterval),
        autoWallpaperWifiOnly = saved.wallpaperUnmetered,
        onSetWidgetSource = null,
        onSetWidgetShowInfo = null,
        onSetAutoWallpaperEnabled = { enabled ->
            if (enabled) confirm = true else save { it.copy(autoWallpaper = false) }
        },
        onSetAutoWallpaperSource = { source -> save { it.copy(wallpaperSource = source.value) } },
        onSetAutoWallpaperTarget = null,
        onSetAutoWallpaperInterval = { interval -> save { it.copy(wallpaperInterval = interval.value) } },
        onSetAutoWallpaperWifiOnly = { unmetered -> save { it.copy(wallpaperUnmetered = unmetered) } },
        onApplyWallpaperNow = {
            if (!busy) {
                busy = true
                app.runTask(Res.string.viewer_msg_wallpaper_failed_generic) {
                    try {
                        rotation.apply(automatic = false)
                    } finally {
                        busy = false
                    }
                }
            }
        },
        unavailableReason = when {
            !rotation.supported -> stringResource(Res.string.desktop_wallpaper_unavailable)
            session.active == null -> stringResource(Res.string.desktop_wallpaper_login)
            else -> null
        },
    )
    if (confirm) ConfirmDialog(
        title = stringResource(Res.string.desktop_wallpaper_enable),
        message = stringResource(Res.string.desktop_wallpaper_enable_message),
        variant = ConfirmDialogVariant.NEUTRAL,
        confirmText = stringResource(Res.string.common_confirm),
        onDismiss = { confirm = false },
        onConfirm = {
            confirm = false
            save { it.copy(autoWallpaper = true, lastWallpaperTime = now()) }
        },
    )
}
