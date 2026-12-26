package com.pixiv.reader.core.data

import com.google.gson.JsonParser
import com.pixiv.reader.core.common.model.limitedWindow
import com.pixiv.reader.core.common.download.DownloadPageScope
import com.pixiv.reader.core.common.download.checkedPage
import com.pixiv.reader.core.common.download.pageScope
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.download.novelExports
import com.pixiv.reader.core.database.dao.NovelExportRow
import com.pixiv.reader.core.database.dao.DownloadListDao
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.target
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.ugoira.archiveUrl
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

class DownloadRepository @Inject constructor(
    private val lists: DownloadListDao,
    private val batches: BatchDownloadDao,
    private val pixivRepository: PixivRepository,
) {
    private val owner = pixivRepository.pixivApi.session.loggedInUid
    val generation = pixivRepository.pixivApi.session.snapshot().generation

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
            rows.limitedWindow(limit)
        }.flowOn(Dispatchers.Default)
    }

    suspend fun linkSnapshot(): List<DownloadEntryEntity> =
        lists.page(listOf("illust", "ugoira"), format = null, priority = null, limit = -1)

    fun visibleBatches(): Flow<List<BatchDownloadEntity>> =
        if (owner > 0L) batches.observeVisibleBatchesForAccount(owner) else flowOf(emptyList())

    fun activeBatch(authorId: Long): Flow<BatchDownloadEntity?> =
        if (owner > 0L) batches.observeActiveByLockKey(BatchDownloadEntity.activeLockKey(owner, authorId))
        else flowOf(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun exports(selection: Flow<Pair<Long?, Long?>>): Flow<NovelExports> =
        selection.distinctUntilChanged().flatMapLatest { (novel, series) ->
            if (novel == null && series == null) flowOf(NovelExports())
            else lists.observeNovelExports(novel, series).map { rows ->
                novelExports(novel, series, rows, NovelExportRow::exportTarget, NovelExportRow::status)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

    fun linkCheck(): () -> Boolean {
        val client = pixivRepository.pixivApi
        return { owner > 0 && client === pixivRepository.pixivApi && generation == client.session.snapshot().generation }
    }

    suspend fun collectOriginalUrls(
        targets: List<DownloadEntryEntity>,
        current: () -> Boolean,
    ): DownloadLinks = withContext(Dispatchers.IO) {
        val api = pixivRepository.api
        resolveDownloadLinks(targets, current) { entry ->
            if (entry.targetType == "ugoira") {
                val meta = api.getUgoiraMetadata(entry.targetId).ugoira_metadata
                listOf(meta?.archiveUrl(highQuality = true))
            } else {
                val illust = api.getIllust(entry.targetId).illust
                illust?.takeIf { it.id == entry.targetId }?.toPages().orEmpty().map { it.originalUrl }
            }
        }
    }
}

internal suspend fun resolveDownloadLinks(
    targets: List<DownloadEntryEntity>,
    current: () -> Boolean = { true },
    fetch: suspend (DownloadEntryEntity) -> List<String?>,
): DownloadLinks = resolveOriginalLinks(targets, current, DownloadEntryEntity::exportSnapshot, fetch)

private fun DownloadEntryEntity.exportSnapshot(): ExportSnapshot {
    val json = payloadJson ?: return ExportSnapshot(target, pageCount, emptyList(), coverUrl)
    val snapshot = JsonParser.parseString(json).asJsonObject
    snapshot.get("id")?.let { require(it.asString.toLong() == targetId) }
    val page = checkedPage(scopeKey, DownloadPageScope.pageIndexFrom(snapshot))
    val expected = maxOf(pageCount, snapshot.get("pageCount")?.asInt ?: 0)
    val originals = snapshot.get("originalUrls")?.takeIf { it.isJsonArray }?.asJsonArray
    val pages = originals?.map { it.takeIf { url -> url.isJsonPrimitive && url.asJsonPrimitive.isString }?.asString }
    val key = if (page == null) target else target.copy(scope = pageScope(page))
    return ExportSnapshot(key, expected, pages.orEmpty(), coverUrl)
}
