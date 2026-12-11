package com.pixiv.reader.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pixiv.reader.app.MainActivity
import com.pixiv.reader.app.R
import com.pixiv.reader.core.common.config.WidgetSource
import java.io.File

/**
 * 每日排行桌面小组件：展示当日安全级插画排行，支持点击封面直达作品详情与一键换图刷新。
 */
class DailyRankingWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        renderAll(context, appWidgetManager, appWidgetIds)
        enqueueRefresh(context, advance = false)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            enqueueRefresh(context, advance = true)
        }
    }

    companion object {
        const val ACTION_REFRESH = "com.pixiv.reader.action.WIDGET_DAILY_RANKING_REFRESH"
        internal const val PREFS_NAME = "widget_daily_ranking"
        internal const val KEY_ILLUST_ID = "illust_id"
        internal const val KEY_TITLE = "title"
        internal const val KEY_AUTHOR = "author"
        internal const val KEY_RANK = "rank"
        internal const val KEY_CURSOR = "cursor"
        internal const val KEY_SOURCE = "source"
        internal const val KEY_SHOW_INFO = "show_info"
        internal const val COVER_FILE_NAME = "widget_daily_ranking_cover.jpg"
        private const val UNIQUE_WORK_NAME = "widget_daily_ranking_refresh"

        fun updateShowInfo(context: Context, showInfo: Boolean) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_SHOW_INFO, showInfo)
                .apply()
            renderAll(context)
        }

        fun enqueueRefresh(context: Context, advance: Boolean) {
            val request = OneTimeWorkRequestBuilder<DailyRankingWidgetWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setInputData(workDataOf(DailyRankingWidgetWorker.KEY_ADVANCE to advance))
                .build()
            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun renderAll(
            context: Context,
            manager: AppWidgetManager = AppWidgetManager.getInstance(context),
            widgetIds: IntArray = manager.getAppWidgetIds(
                ComponentName(context, DailyRankingWidgetProvider::class.java),
            ),
        ) {
            if (widgetIds.isEmpty()) return
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val illustId = prefs.getLong(KEY_ILLUST_ID, 0L)
            val title = prefs.getString(KEY_TITLE, null).orEmpty()
            val author = prefs.getString(KEY_AUTHOR, null).orEmpty()
            val rank = prefs.getInt(KEY_RANK, 0)
            val source = WidgetSource.from(prefs.getInt(KEY_SOURCE, WidgetSource.DAILY_RANKING.value))
            val showInfo = prefs.getBoolean(KEY_SHOW_INFO, true)
            val coverFile = File(context.cacheDir, COVER_FILE_NAME)
            val bitmap = if (coverFile.isFile && coverFile.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(coverFile.path) }.getOrNull()
            } else {
                null
            }

            val openIntent = if (illustId > 0L) {
                Intent(Intent.ACTION_VIEW, Uri.parse("pixiv://illust/$illustId"), context, MainActivity::class.java)
            } else {
                Intent(context, MainActivity::class.java)
            }.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val openPending = PendingIntent.getActivity(
                context,
                REQUEST_CODE_OPEN,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val refreshIntent = Intent(context, DailyRankingWidgetProvider::class.java).apply {
                action = ACTION_REFRESH
            }
            val refreshPending = PendingIntent.getBroadcast(
                context,
                REQUEST_CODE_REFRESH,
                refreshIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val badgeText = when (source) {
                WidgetSource.DAILY_RANKING -> if (rank > 0) {
                    context.getString(R.string.widget_daily_ranking_badge_rank, rank)
                } else {
                    context.getString(R.string.widget_daily_ranking_badge)
                }
                WidgetSource.RECOMMENDED -> context.getString(R.string.widget_source_recommended)
                WidgetSource.FOLLOW_NEW -> context.getString(R.string.widget_source_follow)
                WidgetSource.MY_BOOKMARKS -> context.getString(R.string.widget_source_bookmarks)
            }
            val displayTitle = title.ifBlank { context.getString(R.string.widget_daily_ranking_placeholder_title) }
            val displayAuthor = author.ifBlank { context.getString(R.string.widget_daily_ranking_placeholder_subtitle) }

            for (appWidgetId in widgetIds) {
                val views = RemoteViews(context.packageName, R.layout.widget_daily_ranking)
                views.setTextViewText(R.id.widget_badge, badgeText)
                views.setTextViewText(R.id.widget_title, displayTitle)
                views.setTextViewText(R.id.widget_author, displayAuthor)
                views.setViewVisibility(R.id.widget_info_container, if (showInfo) View.VISIBLE else View.GONE)
                if (bitmap != null) {
                    views.setImageViewBitmap(R.id.widget_cover, bitmap)
                }
                views.setOnClickPendingIntent(R.id.widget_root, openPending)
                views.setOnClickPendingIntent(R.id.widget_refresh, refreshPending)
                manager.updateAppWidget(appWidgetId, views)
            }
        }

        private const val REQUEST_CODE_OPEN = 9001
        private const val REQUEST_CODE_REFRESH = 9002
    }
}
