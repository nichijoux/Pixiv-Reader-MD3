package com.pixiv.reader.app

import android.app.Application
import androidx.work.Configuration
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.pixiv.reader.app.actions.AppCardActions
import com.pixiv.reader.app.wallpaper.AutoWallpaperScheduler
import com.pixiv.reader.app.widget.DailyRankingWidgetProvider
import com.pixiv.reader.app.widget.widgetSelection
import com.pixiv.reader.core.common.config.StartupHost
import com.pixiv.reader.core.common.config.disclaimerConfirmed
import com.pixiv.reader.core.datastore.DeviceSettings
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.datastore.readStartupPrefsSync
import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.DownloadCoordinator
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.SessionRepository
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltAndroidApp
class PixivApp : Application(), Configuration.Provider, ImageLoaderFactory, StartupHost {

    // 懒注入网络仓库，避免冷启动 Application.onCreate 阶段立即构造多组 OkHttpClient 与 Retrofit
    @Inject
    lateinit var pixivRepository: Lazy<PixivRepository>

    @Inject
    lateinit var fanboxRepository: Lazy<FanboxRepository>

    @Inject
    lateinit var appCardActions: AppCardActions

    @Inject
    lateinit var downloadCompletionNotifier: DownloadCompletionNotifier

    @Inject
    lateinit var batchDownloadLauncher: Lazy<BatchDownloadLauncher>

    @Inject
    lateinit var downloadCoordinator: Lazy<DownloadCoordinator>

    @Inject
    lateinit var sessionRepository: Lazy<SessionRepository>

    @Inject
    lateinit var userPreferences: Lazy<UserPreferences>

    override fun onCreate() {
        super.onCreate()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        appCardActions.start(appScope)
        appScope.launch(Dispatchers.IO) {
            startWhenAccepted { startServices(appScope) }
        }
    }

    override val accepted get() = userPreferences.get().disclaimerAcceptedVersion.map { disclaimerConfirmed(it) }

    private fun startServices(appScope: CoroutineScope) {
        // 旧版离线残留目录移到后台 IO 线程清理，避免阻塞冷启动主线程
        appScope.launch(Dispatchers.IO) {
            runCatching { File(filesDir, "offline").deleteRecursively() }
        }
        downloadCompletionNotifier.start(appScope)
        // 冷启动对账 Room 与 WorkManager，批次和独立下载分别处理。
        appScope.launch(Dispatchers.IO) {
            runCatching { batchDownloadLauncher.get().reconcileOnStartup() }
            runCatching { downloadCoordinator.get().reconcileOnStartup() }
        }
        appScope.launch {
            sessionRepository.get().logoutEvents.collect { event ->
                runCatching {
                    batchDownloadLauncher.get().onSessionInvalidated(event.accountId, event.explicitLogout)
                }
            }
        }
        appScope.launch(Dispatchers.IO) {
            sessionRepository.get().activeUid.collect {
                runCatching { DailyRankingWidgetProvider.syncContent(this@PixivApp) }
            }
        }
        appScope.launch(Dispatchers.IO) {
            var previous: DeviceSettings? = null
            userPreferences.get().deviceSettings.collect { current ->
                val before = previous
                previous = current
                val old = before?.values
                val next = current.values
                if (before != null && before.widgetSelection() != current.widgetSelection()) {
                    runCatching { DailyRankingWidgetProvider.syncContent(this@PixivApp, invalidate = true) }
                }
                if (old?.widgetShowInfo != next.widgetShowInfo) {
                    runCatching { DailyRankingWidgetProvider.updateShowInfo(this@PixivApp, next.widgetShowInfo) }
                }
                if (old == null || old.wallpaperEnabled != next.wallpaperEnabled ||
                    old.wallpaperInterval != next.wallpaperInterval || old.wallpaperUnmetered != next.wallpaperUnmetered
                ) runCatching {
                    AutoWallpaperScheduler.syncSchedule(
                        this@PixivApp, next.wallpaperEnabled, next.wallpaperInterval, next.wallpaperUnmetered,
                    )
                }
            }
        }
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun newImageLoader(): ImageLoader {
        val diskCacheBytes = runCatching { readStartupPrefsSync(this).device.values.cacheLimit.bytes }
            .getOrDefault(IMAGE_DISK_CACHE_BYTES)
        val repository = pixivRepository.get()
        return ImageLoader.Builder(this)
            .callFactory { repository.imageCalls }
            .components {
                add(PixivImageInterceptor(repository.imageRequests) { url ->
                    val current = repository.interactionVersion()
                    if (url?.startsWith("https://downloads.fanbox.cc/", true) == true) {
                        current to fanboxRepository.get().sessionVersion()
                    } else current
                })
            }
            .memoryCache {
                MemoryCache.Builder(this)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(cacheDir, "image_cache"))
                    .maxSizeBytes(diskCacheBytes)
                    .build()
            }
            // 无透明通道缩略图优先 RGB_565 解码（内存占用减半）；pximg.net 静态资源 URL 不可变，忽略缓存头提高磁盘复用率；
            // 关闭全局 crossfade 避免瀑布流高速滑动时全屏多图同时 alpha 混合加重 GPU 负担。
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .crossfade(false)
            .build()
    }

    private companion object {
        const val IMAGE_DISK_CACHE_BYTES = 256L * 1024L * 1024L
    }
}
