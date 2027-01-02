package com.pixiv.reader.app.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.pixiv.reader.app.MainActivity
import com.pixiv.reader.app.R
import com.pixiv.reader.core.common.config.WidgetSource
import dagger.hilt.android.EntryPointAccessors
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
        internal const val KEY_OWNER_UID = "owner_uid"
        private const val LEGACY_COVER_NAME = "widget_daily_ranking_cover.jpg"
        private const val UNIQUE_WORK_NAME = "widget_daily_ranking_refresh"
        private val contentLock = Any()
        @Volatile
        internal var contentVersion = 0L
            private set

        internal fun <T> withContentLock(action: () -> T): T = synchronized(contentLock, action)

        internal fun coverFile(context: Context, uid: Long): File =
            File(context.cacheDir, "widget_daily_ranking_cover_$uid.jpg")

        private fun currentAccount(context: Context): WidgetAccount {
            val entryPoint = EntryPointAccessors.fromApplication(
                context.applicationContext,
                DailyRankingWidgetEntryPoint::class.java,
            )
            return WidgetAccount.from(entryPoint.sessionManager())
        }

        internal fun syncContent(context: Context, invalidate: Boolean = false) {
            val manager = AppWidgetManager.getInstance(context)
            val widgetIds = manager.getAppWidgetIds(ComponentName(context, DailyRankingWidgetProvider::class.java))
            if (widgetIds.isEmpty() && !invalidate) return
            val changed = withContentLock {
                val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val previousOwner = prefs.getLong(KEY_OWNER_UID, WidgetAccount.UNKNOWN_OWNER)
                if (!invalidate && currentAccount(context).ownsCache(previousOwner)) return@withContentLock false
                contentVersion++
                prefs.edit {
                    remove(KEY_OWNER_UID)
                    remove(KEY_ILLUST_ID)
                    remove(KEY_TITLE)
                    remove(KEY_AUTHOR)
                    remove(KEY_RANK)
                    remove(KEY_CURSOR)
                    remove(KEY_SOURCE)
                }
                if (previousOwner >= 0L) coverFile(context, previousOwner).delete()
                File(context.cacheDir, LEGACY_COVER_NAME).delete()
                renderAll(context, manager, widgetIds)
                true
            }
            if (changed && widgetIds.isNotEmpty()) enqueueRefresh(context, advance = false)
        }

        fun updateShowInfo(context: Context, showInfo: Boolean) = withContentLock {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_SHOW_INFO) || prefs.getBoolean(KEY_SHOW_INFO, true) != showInfo) {
                prefs.edit { putBoolean(KEY_SHOW_INFO, showInfo) }
            }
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
        ): Unit = withContentLock {
            if (widgetIds.isEmpty()) return@withContentLock
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val current = currentAccount(context)
            val ownsCache = current.ownsCache(prefs.getLong(KEY_OWNER_UID, WidgetAccount.UNKNOWN_OWNER))
            val illustId = if (ownsCache) prefs.getLong(KEY_ILLUST_ID, 0L) else 0L
            val title = if (ownsCache) prefs.getString(KEY_TITLE, null).orEmpty() else ""
            val author = if (ownsCache) prefs.getString(KEY_AUTHOR, null).orEmpty() else ""
            val rank = if (ownsCache) prefs.getInt(KEY_RANK, 0) else 0
            val source = if (ownsCache) {
                WidgetSource.from(prefs.getInt(KEY_SOURCE, WidgetSource.DAILY_RANKING.value))
            } else {
                WidgetSource.DAILY_RANKING
            }
            val showInfo = prefs.getBoolean(KEY_SHOW_INFO, true)
            val coverFile = coverFile(context, current.uid)
            val bitmap = if (ownsCache && coverFile.isFile && coverFile.length() > 0L) {
                runCatching { BitmapFactory.decodeFile(coverFile.path) }.getOrNull()
            } else {
                null
            }

            val openIntent = if (illustId > 0L) {
                Intent(Intent.ACTION_VIEW, "pixiv://illust/$illustId".toUri(), context, MainActivity::class.java)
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
                    context.getString(R.string.widget_daily_ranking_name)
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
                } else {
                    views.setImageViewResource(R.id.widget_cover, 0)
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
