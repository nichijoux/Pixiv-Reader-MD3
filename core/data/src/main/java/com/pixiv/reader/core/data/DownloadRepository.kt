package com.pixiv.reader.core.data

import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

class DownloadRepository @Inject constructor(
    private val entries: DownloadEntryDao,
    private val batches: BatchDownloadDao,
    private val pixivRepository: PixivRepository,
) {
    private val owner = pixivRepository.pixivApi.session.loggedInUid

    // 本地文件跨账号共享，批次按创建页面时的账号隔离。
    fun entries() = entries.observeAll()

    fun visibleBatches(): Flow<List<BatchDownloadEntity>> =
        if (owner > 0L) batches.observeVisibleBatchesForAccount(owner) else flowOf(emptyList())

    fun activeBatch(authorId: Long): Flow<BatchDownloadEntity?> =
        if (owner > 0L) batches.observeActiveByLockKey(BatchDownloadEntity.activeLockKey(owner, authorId))
        else flowOf(null)

    suspend fun awaitNovelExport(id: Long, format: String, scopeKey: String) {
        entries.observeStatus("novel", id, format, scopeKey).first { status ->
            status == null || status == DownloadEntryEntity.STATUS_DONE || status == DownloadEntryEntity.STATUS_FAILED
        }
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
            val fetched = try {
                if (entry.targetType == "ugoira") {
                    val meta = pixivRepository.api.getUgoiraMetadata(entry.targetId).ugoira_metadata
                    listOfNotNull(meta?.zip_urls?.large ?: meta?.zip_urls?.medium)
                } else {
                    val illust = pixivRepository.api.getIllust(entry.targetId).illust
                    illust?.toPages().orEmpty().mapNotNull { it.originalUrl?.takeIf(String::isNotBlank) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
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
