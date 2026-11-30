package com.pixiv.reader.feature.user.state

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkManager
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.download.ArtifactKey
import com.pixiv.reader.core.network.download.BatchDownloadLauncher
import com.pixiv.reader.core.network.download.ClaimOutcome
import com.pixiv.reader.core.network.download.DownloadClaimRegistry
import com.pixiv.reader.core.network.download.DownloadQueue
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** 作品段涵盖插画/漫画/动图，小说段含 txt/epub/md/pdf/docx。 */
enum class DownloadFilter(@param:StringRes val labelRes: Int) {
    ILLUST(R.string.downloads_filter_illust),
    NOVEL(R.string.downloads_filter_novel),
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloadEntryDao: DownloadEntryDao,
    batchDownloadDao: BatchDownloadDao,
    private val batchDownloadLauncher: BatchDownloadLauncher,
    private val downloadClaimRegistry: DownloadClaimRegistry,
    pixivRepository: PixivRepository,
) : ViewModel() {

    val entries: StateFlow<List<DownloadEntryEntity>> =
        downloadEntryDao.observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val visibleBatches: StateFlow<List<BatchDownloadEntity>> =
        pixivRepository.pixivApi.session.loggedInUid.let { ownerUid ->
            if (ownerUid > 0L) {
                batchDownloadDao.observeVisibleBatchesForAccount(ownerUid)
            } else {
                kotlinx.coroutines.flow.flowOf(emptyList())
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun cancelBatch(batchId: Long) {
        viewModelScope.launch { batchDownloadLauncher.cancel(batchId) }
    }

    fun retryFailedBatch(batchId: Long) {
        viewModelScope.launch { batchDownloadLauncher.retryFailed(batchId) }
    }

    fun resumePausedBatch(batchId: Long) {
        viewModelScope.launch { batchDownloadLauncher.resumePaused(batchId) }
    }

    fun dismissBatch(batchId: Long) {
        viewModelScope.launch { batchDownloadLauncher.dismiss(batchId) }
    }

    /**
     * 认领边界内校验并条件删除：防止确认弹窗期间批次接管同一作品后被旧快照误删目录或行。
     */
    fun delete(
        entry: DownloadEntryEntity,
        onBlocked: () -> Unit = {},
    ): Boolean {
        if (entry.activeBatchId != null) {
            onBlocked()
            return false
        }
        viewModelScope.launch {
            val key = ArtifactKey.fromEntry(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
            val outcome = downloadClaimRegistry.withClaim(key) {
                val latest = downloadEntryDao.get(entry.targetType, entry.targetId, entry.format, entry.scopeKey)
                if (latest?.activeBatchId != null) return@withClaim false
                if (entry.status != DownloadEntryEntity.STATUS_DONE) {
                    runCatching {
                        WorkManager.getInstance(context).cancelAllWorkByTag(
                            DownloadQueue.workTag(entry.targetType, entry.targetId, entry.format, entry.scopeKey),
                        )
                    }
                }
                val deletedRows = downloadEntryDao.deleteIfUnowned(
                    type = entry.targetType,
                    targetId = entry.targetId,
                    format = entry.format,
                    scopeKey = entry.scopeKey,
                )
                if (deletedRows <= 0) return@withClaim false
                withContext(Dispatchers.IO) {
                    (latest?.localPath ?: entry.localPath)?.let { path ->
                        runCatching {
                            if (path.startsWith("content://")) {
                                context.contentResolver.delete(path.toUri(), null, null)
                            } else {
                                val file = File(path)
                                if (file.exists() && file.canonicalPath.startsWith(context.filesDir.canonicalPath)) {
                                    // 多页插画下载存的是目录（Downloads/pixiv_{id}/）
                                    if (file.isDirectory) file.deleteRecursively() else file.delete()
                                }
                            }
                        }
                    }
                }
                true
            }
            if (outcome is ClaimOutcome.Busy || (outcome is ClaimOutcome.Acquired && !outcome.value)) {
                onBlocked()
            }
        }
        return true
    }

}
