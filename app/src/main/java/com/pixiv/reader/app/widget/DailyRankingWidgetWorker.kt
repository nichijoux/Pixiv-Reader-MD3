package com.pixiv.reader.app.widget

import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.api.PixivConstants
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.WidgetSource
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DailyRankingWidgetEntryPoint {
    fun pixivRepository(): PixivRepository
    fun sessionManager(): SessionManager
    fun userPreferences(): UserPreferences
}

/**
 * 后台拉取当日安全级排行榜并缓存缩放封面，更新所有每日排行桌面小组件。
 */
class DailyRankingWidgetWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!applicationContext.canStartBackgroundWork()) return@withContext Result.retry()
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            DailyRankingWidgetEntryPoint::class.java,
        )
        val repository = entryPoint.pixivRepository()
        val preferences = entryPoint.userPreferences()
        val sessionManager = entryPoint.sessionManager()
        val account = WidgetAccount.from(sessionManager)
        val workerContext = currentCoroutineContext()
        val advance = inputData.getBoolean(KEY_ADVANCE, false)

        val result = runCatching {
            val hideAi = preferences.hideAi.first()
            val blockedUsers = preferences.blockedUserIds.first()
            val blockedWorks = preferences.blockedTargets.first()
            val widgetSource = preferences.widgetSource.first()
            val showInfo = preferences.widgetShowInfo.first()

            val rawIllusts: List<Illust> = fetchIllustsForSource(repository, widgetSource, account.uid)
            val safePool = selectWidgetRanking(rawIllusts, hideAi, blockedUsers, blockedWorks)

            if (safePool.isEmpty()) return@runCatching false

            val prefs = applicationContext.getSharedPreferences(
                DailyRankingWidgetProvider.PREFS_NAME,
                Context.MODE_PRIVATE,
            )
            val prevSource = prefs.getInt(DailyRankingWidgetProvider.KEY_SOURCE, WidgetSource.DAILY_RANKING.value)
            val previousOwner = prefs.getLong(DailyRankingWidgetProvider.KEY_OWNER_UID, WidgetAccount.UNKNOWN_OWNER)
            val prevCursor = if (account.ownsCache(previousOwner) && prevSource == widgetSource.value) {
                prefs.getInt(DailyRankingWidgetProvider.KEY_CURSOR, 0)
            } else {
                0
            }
            val nextIndex = if (advance) {
                (prevCursor + 1) % safePool.size
            } else {
                prevCursor.coerceIn(0, safePool.lastIndex)
            }
            val picked = safePool[nextIndex]
            val illust = picked.illust
            val staging = File.createTempFile("widget_cover_", ".tmp", applicationContext.cacheDir)
            try {
                downloadScaledCover(repository, picked.coverUrl, staging)
                DailyRankingWidgetProvider.withContentLock {
                    workerContext.ensureActive()
                    if (account != WidgetAccount.from(sessionManager)) return@withContentLock false
                    val coverFile = DailyRankingWidgetProvider.coverFile(applicationContext, account.uid)
                    Files.move(staging.toPath(), coverFile.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    prefs.edit()
                        .putLong(DailyRankingWidgetProvider.KEY_OWNER_UID, account.uid)
                        .putLong(DailyRankingWidgetProvider.KEY_ILLUST_ID, illust.id)
                        .putString(DailyRankingWidgetProvider.KEY_TITLE, illust.title.orEmpty())
                        .putString(DailyRankingWidgetProvider.KEY_AUTHOR, illust.user?.name.orEmpty())
                        .putInt(DailyRankingWidgetProvider.KEY_RANK, if (widgetSource == WidgetSource.DAILY_RANKING) picked.rank else 0)
                        .putInt(DailyRankingWidgetProvider.KEY_CURSOR, nextIndex)
                        .putInt(DailyRankingWidgetProvider.KEY_SOURCE, widgetSource.value)
                        .putBoolean(DailyRankingWidgetProvider.KEY_SHOW_INFO, showInfo)
                        .apply()
                    true
                }
            } finally {
                staging.delete()
            }
        }.onFailure { if (it is CancellationException) throw it }

        result.onSuccess { updated ->
            if (updated) {
                DailyRankingWidgetProvider.renderAll(applicationContext)
            }
        }.onFailure { e ->
            Log.w(TAG, "刷新每日排行小组件失败", e)
        }

        if (result.isSuccess) Result.success() else Result.retry()
    }

    private suspend fun fetchIllustsForSource(
        repository: PixivRepository,
        source: WidgetSource,
        uid: Long,
    ): List<Illust> {
        if (uid <= 0L) return repository.api.getWalkthrough().illusts
        val fetched = when (source) {
            WidgetSource.DAILY_RANKING -> repository.api.getRanking(mode = PixivConstants.RANK_DAY).illusts
            WidgetSource.RECOMMENDED -> repository.api.getRecommendedIllusts(includeRanking = false).illusts
            WidgetSource.FOLLOW_NEW -> repository.api.getFollowingIllusts(restrict = PixivConstants.RESTRICT_ALL).illusts
            WidgetSource.MY_BOOKMARKS ->
                repository.api.getUserBookmarkedIllusts(uid, PixivConstants.RESTRICT_PUBLIC).illusts
        }
        return fetched.ifEmpty { repository.api.getRanking(mode = PixivConstants.RANK_DAY).illusts }
    }

    /** 通过 imageClient 拉图并按最长边 600px 等比缩放后落盘，防止 RemoteViews 超过 Binder 大小上限。 */
    private suspend fun downloadScaledCover(repository: PixivRepository, url: String, staging: File) {
        val request = Request.Builder().url(url).build()
        val bytes = repository.imageClient.newCall(request).executeCancellable { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            resp.body.bytes()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight).coerceAtLeast(1)
        var sample = 1
        while (longest / (sample * 2) >= MAX_COVER_EDGE) {
            sample *= 2
        }
        val decoded = BitmapFactory.decodeByteArray(
            bytes,
            0,
            bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample },
        ) ?: error("Failed to decode widget cover")

        val finalBitmap = if (maxOf(decoded.width, decoded.height) > MAX_COVER_EDGE) {
            val scale = MAX_COVER_EDGE.toFloat() / maxOf(decoded.width, decoded.height).toFloat()
            val w = (decoded.width * scale).toInt().coerceAtLeast(1)
            val h = (decoded.height * scale).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        try {
            FileOutputStream(staging).use { out ->
                check(finalBitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)) { "Failed to encode widget cover" }
            }
        } finally {
            finalBitmap.recycle()
        }
    }

    companion object {
        private const val TAG = "DailyRankingWidget"
        const val KEY_ADVANCE = "advance"
        private const val MAX_COVER_EDGE = 600
    }
}
