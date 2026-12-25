package com.pixiv.reader.app.wallpaper

import android.app.WallpaperManager
import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import android.graphics.BitmapFactory
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.AutoWallpaperSource
import com.pixiv.reader.core.common.config.AutoWallpaperTarget
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoWallpaperEntryPoint {
    fun pixivRepository(): PixivRepository
    fun userPreferences(): UserPreferences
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

        val result = runCatching {
            val source = preferences.autoWallpaperSource.first()
            val target = preferences.autoWallpaperTarget.first()
            val hideAi = preferences.hideAi.first()
            val blockedUsers = preferences.blockedUserIds.first()
            val blockedWorks = preferences.blockedTargets.first()

            val illusts = fetchPool(repository, source)
            val metrics = applicationContext.resources.displayMetrics
            val preferPortrait = metrics.heightPixels >= metrics.widthPixels
            val statePrefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastId = statePrefs.getLong(KEY_LAST_ILLUST_ID, 0L)

            val candidate = selectWallpaperCandidate(
                illusts = illusts,
                preferPortrait = preferPortrait,
                hideAi = hideAi,
                blockedUsers = blockedUsers,
                blockedWorks = blockedWorks,
                lastAppliedId = lastId,
            ) ?: return@runCatching false

            applyWallpaper(repository, candidate.imageUrl, target)
            statePrefs.edit().putLong(KEY_LAST_ILLUST_ID, candidate.illustId).apply()
            true
        }.onFailure { if (it is CancellationException) throw it }

        result.onFailure { e ->
            Log.w(TAG, "自动更换壁纸失败", e)
        }
        if (result.isSuccess) Result.success() else Result.retry()
    }

    private suspend fun fetchPool(
        repository: PixivRepository,
        source: AutoWallpaperSource,
    ): List<Illust> {
        val session = repository.pixivApi.session
        if (!session.isLoggedIn) return repository.api.getWalkthrough().illusts
        val fetched = when (source) {
            AutoWallpaperSource.DAILY_RANKING -> repository.api.getRanking(mode = PixivConstants.RANK_DAY).illusts
            AutoWallpaperSource.RECOMMENDED -> repository.api.getRecommendedIllusts(includeRanking = false).illusts
            AutoWallpaperSource.MY_BOOKMARKS -> {
                val uid = session.loggedInUid
                if (uid > 0L) {
                    repository.api.getUserBookmarkedIllusts(uid, PixivConstants.RESTRICT_PUBLIC).illusts
                } else {
                    emptyList()
                }
            }
        }
        return fetched.ifEmpty { repository.api.getRanking(mode = PixivConstants.RANK_DAY).illusts }
    }

    private suspend fun applyWallpaper(
        repository: PixivRepository,
        imageUrl: String,
        target: AutoWallpaperTarget,
    ) {
        val file = File.createTempFile("auto_wallpaper_", ".img", applicationContext.cacheDir)
        try {
            val request = Request.Builder().url(imageUrl).build()
            repository.imageClient.newCall(request).executeCancellable { response ->
                check(response.isSuccessful) { "HTTP ${response.code}" }
                file.outputStream().use { out ->
                    response.body.byteStream().use { input -> input.copyTo(out) }
                }
            }
            val manager = WallpaperManager.getInstance(applicationContext)
            val opts = decodeOptions(file, manager)
            val bitmap = checkNotNull(BitmapFactory.decodeFile(file.path, opts)) {
                "Failed to decode wallpaper bitmap"
            }
            try {
                val flags = when (target) {
                    AutoWallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
                    AutoWallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
                    AutoWallpaperTarget.BOTH -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                }
                manager.setBitmap(bitmap, null, true, flags)
            } finally {
                bitmap.recycle()
            }
        } finally {
            file.delete()
        }
    }

    private fun decodeOptions(file: File, manager: WallpaperManager): BitmapFactory.Options {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        check(bounds.outWidth > 0 && bounds.outHeight > 0)
        val metrics = applicationContext.resources.displayMetrics
        val width = maxOf(metrics.widthPixels, manager.desiredMinimumWidth, 1)
        val height = maxOf(metrics.heightPixels, manager.desiredMinimumHeight, 1)
        val maxPixels = maxOf(12_000_000L, width.toLong() * height)
        var sample = 1
        while (sample <= minOf(bounds.outWidth, bounds.outHeight) / 2) {
            val next = sample * 2
            val coversTarget = bounds.outWidth / next >= width && bounds.outHeight / next >= height
            val exceedsBudget = (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) > maxPixels
            if (!coversTarget && !exceedsBudget) break
            sample = next
        }
        return BitmapFactory.Options().apply { inSampleSize = sample }
    }

    private companion object {
        const val TAG = "AutoWallpaperWorker"
        const val PREFS_NAME = "auto_wallpaper_state"
        const val KEY_LAST_ILLUST_ID = "last_illust_id"
    }
}
