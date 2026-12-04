package com.pixiv.reader.app.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.Request

@EntryPoint
@InstallIn(SingletonComponent::class)
interface DailyRankingWidgetEntryPoint {
    fun pixivRepository(): PixivRepository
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
        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            DailyRankingWidgetEntryPoint::class.java,
        )
        val repository = entryPoint.pixivRepository()
        val preferences = entryPoint.userPreferences()
        val advance = inputData.getBoolean(KEY_ADVANCE, false)

        val result = runCatching {
            val hideAi = preferences.hideAi.first()
            val blockedUsers = preferences.blockedUserIds.first()
            val blockedWorks = preferences.blockedTargets.first()

            val rawIllusts: List<Illust> = if (repository.pixivApi.session.isLoggedIn) {
                repository.api.getRanking(mode = "day").illusts
            } else {
                repository.api.getWalkthrough().illusts
            }
            val safePool = rawIllusts
                .filter { illust ->
                    // 桌面小组件恒跳过 R-18（x_restrict > 0），同时遵守 AI 与本地屏蔽偏好
                    val isR18 = (illust.x_restrict ?: 0) > 0
                    val isAi = illust.illust_ai_type == 2
                    val uid = illust.user?.id ?: 0L
                    !isR18 &&
                        (!hideAi || !isAi) &&
                        uid !in blockedUsers &&
                        "illust:${illust.id}" !in blockedWorks &&
                        !(illust.image_urls?.large ?: illust.image_urls?.medium).isNullOrBlank()
                }
                .take(MAX_POOL_SIZE)

            if (safePool.isEmpty()) return@runCatching false

            val prefs = applicationContext.getSharedPreferences(
                DailyRankingWidgetProvider.PREFS_NAME,
                Context.MODE_PRIVATE,
            )
            val prevCursor = prefs.getInt(DailyRankingWidgetProvider.KEY_CURSOR, 0)
            val nextIndex = if (advance) {
                (prevCursor + 1) % safePool.size
            } else {
                prevCursor.coerceIn(0, safePool.lastIndex)
            }
            val picked = safePool[nextIndex]
            val imageUrl = picked.image_urls?.large
                ?: picked.image_urls?.medium
                ?: return@runCatching false

            val coverFile = File(applicationContext.cacheDir, DailyRankingWidgetProvider.COVER_FILE_NAME)
            downloadScaledCover(repository, imageUrl, coverFile)

            prefs.edit()
                .putLong(DailyRankingWidgetProvider.KEY_ILLUST_ID, picked.id)
                .putString(DailyRankingWidgetProvider.KEY_TITLE, picked.title.orEmpty())
                .putString(DailyRankingWidgetProvider.KEY_AUTHOR, picked.user?.name.orEmpty())
                .putInt(DailyRankingWidgetProvider.KEY_RANK, nextIndex + 1)
                .putInt(DailyRankingWidgetProvider.KEY_CURSOR, nextIndex)
                .apply()
            true
        }

        result.onSuccess { updated ->
            if (updated) {
                DailyRankingWidgetProvider.renderAll(applicationContext)
            }
        }.onFailure { e ->
            Log.w(TAG, "刷新每日排行小组件失败", e)
        }

        if (result.isSuccess) Result.success() else Result.retry()
    }

    /** 通过 imageClient 拉图并按最长边 600px 等比缩放后落盘，防止 RemoteViews 超过 Binder 大小上限。 */
    private fun downloadScaledCover(repository: PixivRepository, url: String, dest: File) {
        val request = Request.Builder().url(url).build()
        val bytes = repository.imageClient.newCall(request).execute().use { resp ->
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
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            FileOutputStream(tmp).use { out ->
                finalBitmap.compress(Bitmap.CompressFormat.JPEG, 86, out)
            }
            if (dest.exists()) dest.delete()
            tmp.renameTo(dest)
        } finally {
            finalBitmap.recycle()
        }
    }

    companion object {
        private const val TAG = "DailyRankingWidget"
        const val KEY_ADVANCE = "advance"
        private const val MAX_POOL_SIZE = 20
        private const val MAX_COVER_EDGE = 600
    }
}
