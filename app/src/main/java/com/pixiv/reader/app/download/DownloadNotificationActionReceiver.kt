package com.pixiv.reader.app.download

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationManagerCompat
import com.pixiv.reader.core.download.BatchWorkerEntryPoint
import com.pixiv.reader.core.download.DownloadWorkerEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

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
                EntryPointAccessors.fromApplication(appContext, DownloadWorkerEntryPoint::class.java)
                    .downloadCoordinator().cancelActive()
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
