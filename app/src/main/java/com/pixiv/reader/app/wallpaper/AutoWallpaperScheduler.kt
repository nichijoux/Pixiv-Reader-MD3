package com.pixiv.reader.app.wallpaper

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pixiv.reader.core.common.config.AutoWallpaperInterval
import java.util.concurrent.TimeUnit

object AutoWallpaperScheduler {
    private const val PERIODIC_WORK_NAME = "auto_wallpaper_periodic"
    private const val ONE_TIME_WORK_NAME = "auto_wallpaper_now"
    internal const val MANUAL_UID = "wallpaper_uid"
    internal const val MANUAL_GENERATION = "wallpaper_generation"

    fun syncSchedule(
        context: Context,
        enabled: Boolean,
        interval: AutoWallpaperInterval,
        wifiOnly: Boolean,
    ) {
        val wm = WorkManager.getInstance(context.applicationContext)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC_WORK_NAME)
            return
        }
        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val request = PeriodicWorkRequestBuilder<AutoWallpaperWorker>(interval.milliseconds, TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(networkType)
                    .build(),
            )
            .build()
        wm.enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        )
    }

    fun runNow(context: Context, uid: Long, generation: Long) {
        val request = OneTimeWorkRequestBuilder<AutoWallpaperWorker>()
            .setInputData(workDataOf(MANUAL_UID to uid, MANUAL_GENERATION to generation))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(ONE_TIME_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }
}
