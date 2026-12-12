package com.pixiv.reader.app.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import androidx.work.await
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.BatchWorkerEntryPoint
import com.pixiv.reader.core.download.DownloadQueue
import com.pixiv.reader.core.download.DownloadWorkerEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 处理通知栏取消下载广播：Worker 捕获 CancellationException 后不会回写数据库，
 * 故须在此同步删除活跃条目，防状态卡在下载中或误发失败通知。
 */
class DownloadNotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val appContext = context.applicationContext
        when (action) {
            ACTION_CANCEL_BATCH -> {
                val batchId = intent.getLongExtra(EXTRA_BATCH_ID, 0L)
                if (batchId <= 0L) return
                runAsyncCancel(
                    appContext = appContext,
                    notificationId = DownloadNotificationManager.batchProgressNotificationId(batchId),
                    failLog = "处理通知栏取消批次失败 batchId=$batchId",
                ) {
                    val ep = EntryPointAccessors.fromApplication(appContext, BatchWorkerEntryPoint::class.java)
                    ep.batchDownloadLauncher().cancel(batchId, requireCurrentAccount = false)
                }
            }

            ACTION_CANCEL_ACTIVE -> runAsyncCancel(
                appContext = appContext,
                notificationId = DownloadNotificationManager.NOTIFICATION_ID_PROGRESS,
                failLog = "处理通知栏取消下载动作失败",
            ) {
                val dao = EntryPointAccessors.fromApplication(appContext, DownloadWorkerEntryPoint::class.java)
                    .downloadEntryDao()
                val workManager = WorkManager.getInstance(appContext)
                // 仅取消普通单项任务，不触碰在途批次条目（批次走 ACTION_CANCEL_BATCH 精确取消）
                val activeEntries = dao.observeAll().first().filter { entry ->
                    entry.activeBatchId == null && (
                        entry.status == DownloadEntryEntity.STATUS_DOWNLOADING ||
                            entry.status == DownloadEntryEntity.STATUS_PENDING
                        )
                }
                activeEntries.forEach { entry ->
                    val tag = DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
                    runCatching { workManager.cancelAllWorkByTag(tag).await() }
                        .onFailure { e -> Log.w(TAG, "取消下载任务失败 tag=$tag", e) }
                    // 条件删除仅清非批次归属行，防止并发接管的批次条目被旧快照误删
                    runCatching {
                        dao.deleteIfUnowned(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
                    }.onFailure { e -> Log.w(TAG, "清理已取消下载条目失败 id=${entry.targetId}", e) }
                }
            }
        }
    }

    private fun runAsyncCancel(
        appContext: Context,
        notificationId: Int,
        failLog: String,
        block: suspend () -> Unit,
    ) {
        // 立即撤销进度通知，避免异步取消完成前卡在状态栏
        runCatching { NotificationManagerCompat.from(appContext).cancel(notificationId) }
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                block()
            } catch (e: Exception) {
                Log.w(TAG, failLog, e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "DownloadNotifReceiver"
        const val ACTION_CANCEL_ACTIVE = "com.pixiv.reader.action.CANCEL_ACTIVE_DOWNLOADS"
        const val ACTION_CANCEL_BATCH = "com.pixiv.reader.action.CANCEL_BATCH_DOWNLOAD"
        const val EXTRA_BATCH_ID = "batchId"
    }
}
