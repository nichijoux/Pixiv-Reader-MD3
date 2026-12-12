package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.DownloadCoordinator
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 作品段涵盖插画/漫画/动图，小说段含 txt/epub/md/pdf/docx。 */
enum class DownloadFilter(@param:StringRes val labelRes: Int) {
    ILLUST(R.string.downloads_filter_illust),
    NOVEL(R.string.downloads_filter_novel),
}

@HiltViewModel
class DownloadsViewModel @Inject constructor(
    downloadEntryDao: DownloadEntryDao,
    batchDownloadDao: BatchDownloadDao,
    private val batchDownloadLauncher: BatchDownloadLauncher,
    private val downloads: DownloadCoordinator,
    private val pixivRepository: PixivRepository,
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

    fun delete(
        entry: DownloadEntryEntity,
        onBlocked: () -> Unit = {},
    ): Boolean {
        if (entry.activeBatchId != null) {
            onBlocked()
            return false
        }
        viewModelScope.launch {
            if (!downloads.delete(entry)) onBlocked()
        }
        return true
    }

    /**
     * 收集指定下载条目的原图 URL 列表：优先读快照内嵌的 originalUrls（零网络），
     * 旧条目缺失时向服务端拉取作品详情补齐，单条失败自动降级封面/作品链接。
     */
    suspend fun collectOriginalUrls(targets: List<DownloadEntryEntity>): List<String> = withContext(Dispatchers.IO) {
        val urls = LinkedHashSet<String>()
        val seenTargets = HashSet<Pair<String, Long>>()
        for (entry in targets) {
            if (entry.targetType == "novel") continue
            if (!seenTargets.add(entry.targetType to entry.targetId)) continue
            val cached = extractOriginalUrlsFromPayload(entry.payloadJson)
            if (cached.isNotEmpty()) {
                urls.addAll(cached)
                continue
            }
            val fetched = runCatching {
                if (entry.targetType == "ugoira") {
                    val meta = pixivRepository.api.getUgoiraMetadata(entry.targetId).ugoira_metadata
                    listOfNotNull(meta?.zip_urls?.large ?: meta?.zip_urls?.medium)
                } else {
                    val illust = pixivRepository.api.getIllust(entry.targetId).illust
                    illust?.toPages().orEmpty().mapNotNull { it.originalUrl?.takeIf(String::isNotBlank) }
                }
            }.getOrDefault(emptyList())
            if (fetched.isNotEmpty()) {
                urls.addAll(fetched)
            } else {
                val fallback = entry.coverUrl?.takeIf { it.isNotBlank() }
                    ?: "https://www.pixiv.net/artworks/${entry.targetId}"
                urls.add(fallback)
            }
        }
        urls.toList()
    }

    private fun extractOriginalUrlsFromPayload(payloadJson: String?): List<String> {
        if (payloadJson.isNullOrBlank()) return emptyList()
        val array = runCatching { org.json.JSONObject(payloadJson).optJSONArray("originalUrls") }.getOrNull()
            ?: return emptyList()
        return buildList(array.length()) {
            for (i in 0 until array.length()) {
                val url = array.optString(i)
                if (url.isNotBlank()) add(url)
            }
        }
    }
}
