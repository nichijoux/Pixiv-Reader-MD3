package com.pixiv.reader.app.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.util.Log
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.api.PixivApi
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import com.pixiv.reader.core.common.media.setWallpaperFromFile
import com.pixiv.reader.core.common.model.WallpaperPlan
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.monitor.NetworkMonitor
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoWallpaperEntryPoint {
    fun pixivRepository(): PixivRepository
    fun userPreferences(): UserPreferences
    fun networkMonitor(): NetworkMonitor
}

/** 定时或手动拉取安全级精选插画并按屏幕比例采样设为桌面/锁屏壁纸。 */
class AutoWallpaperWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!applicationContext.canStartBackgroundWork()) return@withContext Result.retry()
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            AutoWallpaperEntryPoint::class.java,
        )
        val repository = entryPoint.pixivRepository()
        val preferences = entryPoint.userPreferences()

        val monitor = entryPoint.networkMonitor()
        val manualUid = inputData.getLong(AutoWallpaperScheduler.MANUAL_UID, -1)
        val automatic = manualUid < 0
        val api = repository.pixivApi
        suspend fun current(): WallpaperPlan? {
            val owner = api.session.snapshot()
            val uid = owner.account?.user?.id ?: 0L
            if (!automatic && (uid != manualUid ||
                    owner.generation != inputData.getLong(AutoWallpaperScheduler.MANUAL_GENERATION, -1))) return null
            val plan = preferences.wallpaperPlan(uid, owner.generation)
            return plan?.takeIf { api === repository.pixivApi && monitor.isOnline.value && !isStopped }
        }

        try {
            changes.withLock {
                val plan = current() ?: return@withLock
                val metrics = applicationContext.resources.displayMetrics
                val state = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val key = "${KEY_LAST_ILLUST_ID}_${plan.uid}"
                if (!state.contains(KEY_LEGACY_OWNER) && state.contains(KEY_LAST_ILLUST_ID)) {
                    state.edit { putLong(KEY_LEGACY_OWNER, plan.uid) }
                }
                val lastId = if (state.getLong(KEY_LEGACY_OWNER, -1) == plan.uid) KEY_LAST_ILLUST_ID else key
                val candidate = plan.rotate(
                    automatic, ::current, { monitor.isUnmetered.value },
                    pick = { source ->
                        selectWallpaperCandidate(
                            fetchPool(api, source),
                            preferPortrait = metrics.heightPixels >= metrics.widthPixels,
                            hideAi = plan.filters.content.hideAi,
                            blockedUsers = plan.filters.blockedUsers,
                            blockedWorks = plan.filters.blockedWorks,
                            lastAppliedId = state.getLong(lastId, 0L),
                            mutedTags = plan.filters.mutedTags,
                        )
                    },
                    apply = { item, valid -> applyWallpaper(repository, item.imageUrl, plan.target, valid) },
                ) ?: return@withLock
                state.edit { putLong(lastId, candidate.illustId) }
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (api !== repository.pixivApi || isStopped) return@withContext Result.success()
            Log.w(TAG, "自动更换壁纸失败", e)
            Result.retry()
        }
    }

    private suspend fun fetchPool(
        client: PixivApi,
        source: AutoWallpaperSource,
    ): List<Illust> {
        val session = client.session
        val api = client.api
        if (!session.isLoggedIn) return api.getWalkthrough().illusts
        return when (source) {
            AutoWallpaperSource.DAILY_RANKING -> api.getRanking(mode = PixivConstants.RANK_DAY).illusts
            AutoWallpaperSource.RECOMMENDED -> api.getRecommendedIllusts(includeRanking = false).illusts
            AutoWallpaperSource.MY_BOOKMARKS -> {
                val uid = session.loggedInUid
                if (uid > 0L) {
                    api.getUserBookmarkedIllusts(uid, PixivConstants.RESTRICT_PUBLIC).illusts
                } else {
                    emptyList()
                }
            }
        }
    }

    private suspend fun applyWallpaper(
        repository: PixivRepository,
        imageUrl: String,
        target: AutoWallpaperTarget,
        valid: suspend () -> Boolean,
    ): Boolean {
        val file = File.createTempFile("auto_wallpaper_", ".img", applicationContext.cacheDir)
        try {
            val request = Request.Builder().url(imageUrl).build()
            repository.imageClient.newCall(request).executeCancellable { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                file.outputStream().use { out ->
                    response.body.byteStream().use { input -> input.copyTo(out) }
                }
            }
            val flags = when (target) {
                AutoWallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                AutoWallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
                AutoWallpaperTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
            }
            return setWallpaperFromFile(applicationContext, file, flags, valid)
        } finally {
            file.delete()
        }
    }

    private companion object {
        val changes = Mutex()
        const val KEY_LEGACY_OWNER = "last_illust_owner"
        const val TAG = "AutoWallpaperWorker"
        const val PREFS_NAME = "auto_wallpaper_state"
        const val KEY_LAST_ILLUST_ID = "last_illust_id"
    }
}
