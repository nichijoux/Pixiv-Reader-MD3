package com.pixiv.reader.core.data

import com.google.gson.JsonParser
import com.pixiv.reader.core.common.download.DownloadPageScope
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.dao.DownloadListDao
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

class DownloadRepository @Inject constructor(
    private val entries: DownloadEntryDao,
    private val lists: DownloadListDao,
    private val batches: BatchDownloadDao,
    private val pixivRepository: PixivRepository,
) {
    private val owner = pixivRepository.pixivApi.session.loggedInUid

    // 本地文件跨账号共享，批次按创建页面时的账号隔离。
    fun formats() = lists.observeFormats().distinctUntilChanged()

    fun progress() = lists.observeProgress()
        .map { rows -> rows.associate { DownloadTaskKey(it) to it.progress } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun entries(
        types: List<String>,
        format: String?,
        priority: Int?,
        limit: Int,
        matches: ((DownloadEntryEntity) -> Boolean)? = null,
    ): Flow<DownloadWindow> {
        require(limit > 0)
        val chunkSize = if (matches == null) limit + 1 else 256
        return lists.observePage(types, format, priority, chunkSize).mapLatest { first ->
            val rows = if (matches == null) first else {
                searchDownloadWindow(first, chunkSize, limit, matches) { offset ->
                    lists.page(types, format, priority, chunkSize, offset)
                }
            }
            DownloadWindow(rows.take(limit), limit, rows.size > limit)
        }.flowOn(Dispatchers.Default)
    }

    suspend fun linkSnapshot(): List<DownloadEntryEntity> =
        lists.page(listOf("illust", "ugoira"), format = null, priority = null, limit = -1)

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

    suspend fun collectOriginalUrls(targets: List<DownloadEntryEntity>): DownloadLinks = withContext(Dispatchers.IO) {
        resolveDownloadLinks(targets) { entry ->
            if (entry.targetType == "ugoira") {
                val meta = pixivRepository.api.getUgoiraMetadata(entry.targetId).ugoira_metadata
                listOf(meta?.zip_urls?.large ?: meta?.zip_urls?.medium)
            } else {
                val illust = pixivRepository.api.getIllust(entry.targetId).illust
                illust?.takeIf { it.id == entry.targetId }?.toPages().orEmpty().map { it.originalUrl }
            }
        }
    }
}

data class DownloadLinks(val workCount: Int, val urls: List<String>)

internal suspend fun resolveDownloadLinks(
    targets: List<DownloadEntryEntity>,
    fetch: suspend (DownloadEntryEntity) -> List<String?>,
): DownloadLinks {
    val urls = LinkedHashSet<String>()
    val works = HashSet<Long>()
    val fetched = mutableMapOf<Pair<String, Long>, List<String?>>()
    for (entry in targets) {
        currentCoroutineContext().ensureActive()
        if (entry.targetId <= 0L || (entry.targetType != "illust" && entry.targetType != "ugoira")) continue
        val snapshot = try {
            entry.exportSnapshot()
        } catch (_: RuntimeException) {
            // 解析失败时无法确定是整作还是单页，不能补成整作。
            continue
        }
        val resolved = snapshot.urls.ifEmpty {
            val pages = fetched.getOrPut(entry.targetType to entry.targetId) {
                try {
                    fetch(entry)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }
            }
            pages.selectLinks(snapshot.pageIndex)
        }
        if (resolved.isEmpty()) {
            if (snapshot.pageIndex != null) continue
            urls.add(entry.coverUrl?.takeIf(String::isNotBlank) ?: "https://www.pixiv.net/artworks/${entry.targetId}")
        } else {
            urls.addAll(resolved)
        }
        works.add(entry.targetId)
    }
    return DownloadLinks(works.size, urls.toList())
}

private data class ExportSnapshot(val pageIndex: Int?, val urls: List<String>)

private fun DownloadEntryEntity.exportSnapshot(): ExportSnapshot {
    val json = payloadJson ?: return ExportSnapshot(null, emptyList())
    val snapshot = JsonParser.parseString(json).asJsonObject
    snapshot.get("id")?.let { require(it.asString.toLong() == targetId) }
    val page = DownloadPageScope.pageIndexFrom(snapshot)
    val expected = maxOf(pageCount, snapshot.get("pageCount")?.asInt ?: 0)
    require(page == null || (targetType == "illust" && (expected <= 0 || page < expected)))
    val originals = snapshot.get("originalUrls")?.takeIf { it.isJsonArray }?.asJsonArray
    // 旧快照用 mapNotNull 压缩过缺图的数组，无法确认下标时必须按页向详情回查。
    if (originals == null || (page != null && originals.size() != expected)) return ExportSnapshot(page, emptyList())
    val pages = originals.map { it.takeIf { url -> url.isJsonPrimitive && url.asJsonPrimitive.isString }?.asString }
    return ExportSnapshot(page, pages.selectLinks(page))
}

private fun List<String?>.selectLinks(pageIndex: Int?): List<String> =
    (if (pageIndex == null) this else listOf(getOrNull(pageIndex)))
        .filterNotNull()
        .filter { it.isNotBlank() && '\n' !in it && '\r' !in it }
