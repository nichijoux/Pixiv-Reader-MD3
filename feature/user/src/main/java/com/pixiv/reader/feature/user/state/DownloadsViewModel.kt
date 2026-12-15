package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.DownloadCoordinator
import com.pixiv.reader.core.download.DownloadDeleteResult
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 作品段涵盖插画/漫画/动图，小说段含 txt/epub/md/pdf/docx。 */
enum class DownloadFilter(@param:StringRes val labelRes: Int) {
    ILLUST(R.string.downloads_filter_illust),
    NOVEL(R.string.downloads_filter_novel),
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    private val batchDownloadLauncher: BatchDownloadLauncher,
    private val downloads: DownloadCoordinator,
    private val records: DownloadRepository,
) : ViewModel() {

    val entries: StateFlow<List<DownloadEntryEntity>> =
        records.entries()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val visibleBatches: StateFlow<List<BatchDownloadEntity>> =
        records.visibleBatches().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun retry(entry: DownloadEntryEntity, onFailure: () -> Unit) {
        viewModelScope.launch {
            val submitted = try {
                downloads.retry(entry)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (!submitted) onFailure()
        }
    }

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

    fun delete(entry: DownloadEntryEntity, onFailure: (Int) -> Unit) {
        viewModelScope.launch {
            when (downloads.delete(entry)) {
                DownloadDeleteResult.DELETED -> Unit
                DownloadDeleteResult.BUSY -> onFailure(R.string.downloads_delete_busy)
                DownloadDeleteResult.PERMISSION_DENIED -> onFailure(R.string.batch_error_saf_revoked)
                DownloadDeleteResult.FAILED -> onFailure(R.string.downloads_delete_failed)
            }
        }
    }

    suspend fun collectOriginalUrls(targets: List<DownloadEntryEntity>) = records.collectOriginalUrls(targets)
}
