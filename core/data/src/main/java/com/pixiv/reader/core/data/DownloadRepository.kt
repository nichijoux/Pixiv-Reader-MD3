package com.pixiv.reader.core.data

import com.google.gson.JsonParser
import com.pixiv.reader.core.common.download.DownloadPageScope
import com.pixiv.reader.core.database.dao.BatchDownloadDao
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.common.download.LEGACY_PARTIAL_SCOPE
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.download.novelExports
import com.pixiv.reader.core.common.download.novelScopeKey
import com.pixiv.reader.core.common.download.retryChapterIds
import com.pixiv.reader.core.database.dao.NovelExportRow
import com.pixiv.reader.core.database.dao.DownloadListDao
import com.pixiv.reader.core.database.dao.DownloadTaskKey
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.model.toPages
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

    @OptIn(ExperimentalCoroutinesApi::class)
    fun exports(selection: Flow<Pair<Long?, Long?>>): Flow<NovelExports> =
        selection.distinctUntilChanged().flatMapLatest { (novel, series) ->
            if (novel == null && series == null) flowOf(NovelExports())
            else lists.observeNovelExports(novel, series).map { rows ->
                novelExports(novel, series, rows, NovelExportRow::exportTarget, NovelExportRow::status)
            }
        }.distinctUntilChanged().flowOn(Dispatchers.Default)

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

internal fun NovelExportRow.exportTarget(): DownloadTarget? {
    if (scopeKey.isEmpty()) return DownloadTarget("novel", targetId, format, "")
    val id = seriesId ?: return null
    val range = when (scopeKey) {
        "series" -> ""
        LEGACY_PARTIAL_SCOPE -> retryChapterIds(legacySelection)?.let { novelScopeKey(id, it) } ?: return null
        else -> scopeKey
    }
    return DownloadTarget("series", id, format, range)
}

internal suspend fun resolveDownloadLinks(
    targets: List<DownloadEntryEntity>,
    fetch: suspend (DownloadEntryEntity) -> List<String?>,
): DownloadLinks = resolveOriginalLinks(
    targets, { it.targetId }, { it.targetType }, { it.coverUrl }, { it.exportSnapshot() }, fetch,
)

private fun DownloadEntryEntity.exportSnapshot(): ExportSnapshot {
    val json = payloadJson ?: return ExportSnapshot(DownloadPageScope.checkedIndex(scopeKey, null), emptyList())
    val snapshot = JsonParser.parseString(json).asJsonObject
    snapshot.get("id")?.let { require(it.asString.toLong() == targetId) }
    val page = DownloadPageScope.checkedIndex(scopeKey, DownloadPageScope.pageIndexFrom(snapshot))
    val expected = maxOf(pageCount, snapshot.get("pageCount")?.asInt ?: 0)
    require(page == null || (targetType == "illust" && (expected <= 0 || page < expected)))
    val originals = snapshot.get("originalUrls")?.takeIf { it.isJsonArray }?.asJsonArray
    // 旧快照用 mapNotNull 压缩过缺图的数组，无法确认下标时必须按页向详情回查。
    if (originals == null || (page != null && originals.size() != expected)) return ExportSnapshot(page, emptyList())
    val pages = originals.map { it.takeIf { url -> url.isJsonPrimitive && url.asJsonPrimitive.isString }?.asString }
    return ExportSnapshot(page, pages.selectLinks(page))
}
