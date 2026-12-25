package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.network.novel.findNovelMarkerPage

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.config.ReaderThemeMode
import com.pixiv.reader.core.common.model.ReadingCandidate
import com.pixiv.reader.core.common.model.ReadingSource as ReaderSource
import com.pixiv.reader.core.common.model.latestReading
import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.novel.NovelContentLoader
import com.pixiv.reader.core.network.feed.novelSeriesPage
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.network.novel.visibleChapters
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.SessionRepository
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.R
import com.pixiv.reader.feature.reader.data.ReaderChapterCache
import com.pixiv.reader.feature.reader.data.ReaderSessionCaches
import com.pixiv.reader.feature.reader.data.loadLocalDocument
import com.pixiv.reader.feature.reader.data.openDocument
import com.pixiv.reader.feature.reader.data.selectedBook
import com.pixiv.reader.feature.reader.data.translateReaderText
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

sealed interface ReaderLoadState {
    data object Loading : ReaderLoadState

    data object Empty : ReaderLoadState

    data class Ready(
        val novel: Novel,
        val document: NovelDocument,
        val source: ReaderSource,
    ) : ReaderLoadState

    data class Error(val message: UiMessage) : ReaderLoadState
}

// 部分分册共用下载主键，重导期间入队清单可能与仍可读的旧文件不同，以实际正文区分进度。
internal fun localProgressKey(
    format: String,
    scope: String,
    document: NovelDocument,
    fingerprint: () -> String = { documentFingerprint(document) },
): String {
    val key = "$format:$scope"
    if (scope != "partial") return key
    return key + ":" + fingerprint()
}

// 旧手选文档只存偏移，没有时间戳。有可用的同文件下载记录时以原表为准。
internal fun restoredPosition(
    saved: ReadingProgressEntity?,
    original: Int?,
    length: Int,
): ReadingProgressEntity? {
    val direct = saved?.let { ReadingCandidate(it, it.charOffset, it.updatedAt, 1) }
    val legacy = original?.let {
        val row = ReadingProgressEntity(0, charOffset = it, percentage = if (it > 0 && it >= length) 100 else 0)
        ReadingCandidate(row, it, Long.MIN_VALUE)
    }
    return listOfNotNull(direct, legacy).latestReading()
}

internal fun documentFingerprint(document: NovelDocument): String {
    val digest = MessageDigest.getInstance("SHA-256")
    // 分块按 UTF-16 码元计算，避免为长篇正文再分配一份完整字节数组。
    val buffer = java.nio.ByteBuffer.allocate(8192)
    for (char in document.fullText) {
        buffer.putChar(char)
        if (!buffer.hasRemaining()) {
            digest.update(buffer.array())
            buffer.clear()
        }
    }
    digest.update(buffer.array(), 0, buffer.position())
    return digest.digest().toHexString()
}

@HiltViewModel
class ReaderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val contentLoader: NovelContentLoader,
    private val readingProgressDao: ReadingProgressDao,
    private val downloadEntryDao: DownloadEntryDao,
    private val userPreferences: UserPreferences,
    private val sessionCaches: ReaderSessionCaches,
    private val favoriteActions: FavoriteActions,
    translator: TextTranslator,
    sessionRepository: SessionRepository,
    @ApplicationContext private val context: Context,
) : MessageViewModel() {

    private data class LoadedContent(
        val novel: Novel,
        val document: NovelDocument,
        val source: ReaderSource,
        val progressKey: String = "",
        val publication: DownloadFileRef? = null,
        val fingerprint: String? = null,
    )

    private val documentConverter = ReaderDocumentConverter()
    private val readerChapterCache = sessionCaches.current()
    private val novelId: Long = savedStateHandle.get<Long>("novelId") ?: 0L
    private val localFormat = savedStateHandle.get<String>("format")
    private val localScope = savedStateHandle.get<String>("scope").orEmpty()
    private val resumeKey = savedStateHandle.get<String>("resumeKey")
    private val documentUri = savedStateHandle.get<String>("documentUri")
    internal val isOffline = localFormat != null || resumeKey != null || documentUri != null

    private val _loadState = MutableStateFlow<ReaderLoadState>(ReaderLoadState.Loading)
    val loadState: StateFlow<ReaderLoadState> = _loadState.asStateFlow()

    /** 正文已就绪但进度恢复尚未完成（或失败重试）时的暂存内容。 */
    private var loadedContent: LoadedContent? = null

    // ── 阅读偏好（DataStore 镜像到单一 StateFlow） ──
    private val _prefs = MutableStateFlow(ReaderPrefsState())
    val prefs: StateFlow<ReaderPrefsState> = _prefs.asStateFlow()

    private val tourOwner = sessionRepository.activeUid.value
    val gestureHintComplete: StateFlow<Boolean> = userPreferences.tours(tourOwner)
        .map { !Tour.READER.visible(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    /**
     * 渲染用正文：只换字符，NovelDocument 的 startChar/endChar/textLength 与 fullText 保留原值——
     * 阅读进度与搜索锚点不随转换漂移。document 就绪时先发原文再发转换结果（否则转换期
     * stateIn 缓存 null 会落入空白态），结果按当前原文和转换模式缓存。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val displayDocument: StateFlow<NovelDocument?> =
        combine(
            _loadState.map { (it as? ReaderLoadState.Ready)?.document }.distinctUntilChanged(),
            _prefs.map { it.chineseConvert }.distinctUntilChanged(),
        ) { doc, mode -> doc to mode }
            .flatMapLatest { (doc, mode) ->
                when {
                    doc == null -> flowOf(null)
                    mode == 0 -> flowOf(doc)
                    else -> flow {
                        emit(doc) // 先显示原文，避免转换空窗
                        val conversion = currentCoroutineContext()
                        emit(documentConverter.convert(doc, mode) { conversion.ensureActive() })
                    }.flowOn(Dispatchers.Default)
                }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    // ── 目录 / 搜索 ──
    private val _toc = MutableStateFlow<List<ReaderTocItem>>(emptyList())
    val toc: StateFlow<List<ReaderTocItem>> = _toc.asStateFlow()

    /** 系列目录是否加载中（系列小说需拉取系列内各本）。 */
    private val _tocLoading = MutableStateFlow(false)
    val tocLoading: StateFlow<Boolean> = _tocLoading.asStateFlow()

    internal val searchSession = ReaderSearchSession(viewModelScope) {
        (_loadState.value as? ReaderLoadState.Ready)?.document
    }

    // ── 阅读进度 ──
    private val progress = ReaderProgress()
    val restoreOffset: Int get() = progress.restoreOffset
    val percentage: StateFlow<Int> = progress.percentage.asStateFlow()

    internal val headingIndex = combine(toc, progress.visibleOffset) { items, offset ->
        items.headingIndexAt(offset)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), -1)

    private val readingClient = pixivRepository.pixivApi

    private fun currentConnection() =
        pixivRepository.pixivApi === readingClient && sessionCaches.current() === readerChapterCache

    internal val translationSession = ReaderTranslationSession(
        scope = viewModelScope,
        settings = translator.settings,
        currentDocument = {
            if (currentConnection()) {
                (_loadState.value as? ReaderLoadState.Ready)?.document
            } else null
        },
        translate = { text, settings, lang -> translateReaderText(text, translator, settings, lang) },
    )

    internal fun startTranslation(revision: Long) {
        translationSession.start(revision, progress.visibleOffset.value)
    }

    private val markerSync = ReaderMarkerSync(markerWriteScope, markerWriteMutex, current = {
        !isOffline && novelId > 0 && currentConnection()
    }) { page ->
        val client = readingClient
        val owner = client.session.snapshot()
        check(owner.generation == readerChapterCache.generation)
        if (page == null) client.api.removeNovelMarker(novelId, owner)
        else client.api.addNovelMarker(novelId, page, owner)
    }
    val markState: StateFlow<ToggleUiState> = markerSync.state.asStateFlow()
    private val _markerLookup = MutableStateFlow(ReaderMarkerLookupState.CHECKING)
    internal val markerLookup = _markerLookup.asStateFlow()

    private val _bookmarkState = MutableStateFlow(ToggleUiState.OFF)
    val bookmarkState: StateFlow<ToggleUiState> = _bookmarkState.asStateFlow()

    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState: StateFlow<ToggleUiState> = _watchlistState.asStateFlow()

    private var loadJob: Job? = null
    private var saveJob: Job? = null

    init {
        collectPreferences()
        viewModelScope.launch { translator.settings.collect { translationSession.refreshConsent() } }
        viewModelScope.launch { sessionRepository.activeUid.collect { translationSession.refreshConsent() } }
        if (!isOffline) {
            observeToggle(
                loadState.map { (it as? ReaderLoadState.Ready)?.novel?.series?.id },
                favoriteActions.novelWatchlist,
                _watchlistState,
            )
        }
        // 同步会话级小说收藏覆盖态：详情页或列表卡改收藏后，阅读器顶部菜单要实时跟随。
        viewModelScope.launch {
            favoriteActions.novelBookmarks
                .map { it[novelId] }
                .distinctUntilChanged()
                .collect { bookmarked ->
                    if (!isOffline && bookmarked != null &&
                        !_bookmarkState.value.inFlight && _bookmarkState.value.isOn != bookmarked
                    ) {
                        _bookmarkState.value = ToggleUiState.from(bookmarked)
                    }
                }
        }
    }

    /**
     * 每个收集器在 [bindPref] 内独立处理读取异常，否则 DataStore 读取异常会在 viewModelScope
     * 里变成未捕获异常导致闪退。
     */
    private fun collectPreferences() {
        bindPref(userPreferences.readerFontSize) { copy(fontSize = it) }
        bindPref(userPreferences.readerLineSpacing) { copy(lineHeight = it) }
        bindPref(userPreferences.readerFontFamily) { copy(fontFamily = it) }
        bindPref(userPreferences.readerTheme) { copy(readerTheme = it) }
        bindPref(userPreferences.readerPageMode) { copy(pageMode = it) }
        bindPref(userPreferences.readerDualPageMode) { copy(dualPageMode = it) }
        bindPref(userPreferences.readerBrightness) { withBrightness(it) }
        bindPref(userPreferences.readerFollowSystem) { copy(followSystem = it) }
        bindPref(userPreferences.readerCustomFontPath) { copy(customFontPath = it) }
        bindPref(userPreferences.readerFontWeight) { copy(fontWeight = it) }
        bindPref(userPreferences.readerParagraphIndent) { copy(paragraphIndent = it) }
        bindPref(userPreferences.readerParagraphSpacing) { copy(paragraphSpacing = it) }
        bindPref(userPreferences.readerLetterSpacing) { copy(letterSpacing = it) }
        bindPref(userPreferences.readerChineseConvert) { copy(chineseConvert = it) }
        bindPref(userPreferences.appLanguage) { copy(appLanguage = it) }
        bindPref(userPreferences.viewerVolumeKeyPaging) { copy(volumeKeyPaging = it) }
    }

    /** 订阅偏好流 → 内存态；异常就地处理，保留协程取消语义。 */
    private fun <T> bindPref(flow: Flow<T>, apply: ReaderPrefsState.(T) -> ReaderPrefsState) {
        viewModelScope.launch {
            readerResult { flow.collect { v -> _prefs.update { it.apply(v) } } }
        }
    }

    /** 先同步写内存让 UI 即时响应，再异步落盘（落盘失败只丢持久化，当前会话偏好保留）。 */
    private fun <T> updatePref(
        value: T,
        apply: ReaderPrefsState.(T) -> ReaderPrefsState,
        persist: suspend UserPreferences.(T) -> Unit,
    ) {
        _prefs.update { it.apply(value) }
        viewModelScope.launch { readerResult { userPreferences.persist(value) } }
    }

    fun load() {
        if (loadJob?.isActive == true || _loadState.value is ReaderLoadState.Ready) return
        loadJob = viewModelScope.launch {
            try {
                _loadState.value = ReaderLoadState.Loading
                // 进度恢复失败可复用已加载正文。
                loadedContent?.let { existing ->
                    restoreProgress(existing)
                    return@launch
                }
                if (documentUri != null) {
                    val file = openDocument(context, documentUri)
                    if (file == null) {
                        _loadState.value = ReaderLoadState.Error(UiMessage(R.string.reader_error_open_document))
                        return@launch
                    }
                    val publication = downloadEntryDao.selectedBook(context, documentUri, file.downloadFormat)
                    val fingerprint = withContext(Dispatchers.Default) { documentFingerprint(file.document) }
                    val content = LoadedContent(
                        Novel(title = file.title ?: context.getString(R.string.reader_local_title)),
                        file.document,
                        ReaderSource.LOCAL,
                        progressKey = publication?.let { localProgressKey(it.format, it.scopeKey, file.document) { fingerprint } }
                            ?: fingerprint,
                        publication = publication,
                        fingerprint = fingerprint,
                    )
                    loadedContent = content
                    _toc.value = file.document.documentHeadings()
                    restoreProgress(content)
                    return@launch
                }
                if (novelId <= 0L || (resumeKey != null && localFormat == null)) {
                    _loadState.value = ReaderLoadState.Error(UiMessage(R.string.reader_error_local_file))
                    return@launch
                }
                if (localFormat != null) {
                    val entry = downloadEntryDao.get("novel", novelId, localFormat, localScope)
                        ?.takeIf { it.hasPublishedNovel }
                    val document = entry?.let { loadLocalDocument(context, it) }
                    if (entry == null || document == null) {
                        _loadState.value = ReaderLoadState.Error(UiMessage(R.string.reader_error_local_file))
                        return@launch
                    }
                    val content = LoadedContent(
                        Novel(id = novelId, title = entry.title ?: context.getString(R.string.reader_local_title)),
                        document,
                        ReaderSource.LOCAL,
                        progressKey = withContext(Dispatchers.Default) {
                            localProgressKey(localFormat, localScope, document)
                        },
                    )
                    // 旧版 partial 文件可能已被另一组选章替换，不能借用过期卡片打开新正文。
                    if (resumeKey != null && content.progressKey != resumeKey) {
                        _loadState.value = ReaderLoadState.Error(UiMessage(R.string.reader_error_local_file))
                        return@launch
                    }
                    loadedContent = content
                    _toc.value = document.documentHeadings()
                    restoreProgress(content)
                    return@launch
                }
                // 缓存命中（阅读时预加载过 / 此前刚读过）：跳章秒开
                val cached = readerChapterCache.getChapter(novelId)
                Log.i(
                    TAG,
                    "load novel[$novelId]: 章节缓存命中=${cached != null}（命中则跳过网络/解析，图片仍由 UI 层加载）"
                )
                if (cached != null) {
                    applyLoaded(cached.novel, cached.document)
                } else {
                    val (detail, document, current) = contentLoader.load(novelId).getOrThrow()
                    currentCoroutineContext().ensureActive()
                    if (detail == null) {
                        _loadState.value = ReaderLoadState.Empty
                        return@launch
                    }
                    check(current())
                    readerChapterCache.putChapter(novelId, ReaderChapterCache.Entry(detail, document), current)
                    applyLoaded(detail, document)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "load reader failed", e)
                if (isActive) {
                    _loadState.value = ReaderLoadState.Error(
                        loadFailureMessage(
                            e,
                            R.string.reader_error_load_failed_reason,
                            R.string.reader_error_load_failed,
                        ),
                    )
                }
            }
        }
    }

    private suspend fun applyLoaded(detail: Novel, document: NovelDocument) {
        if (sessionCaches.current() !== readerChapterCache) return
        val content = LoadedContent(detail, document, ReaderSource.ONLINE)
        loadedContent = content
        // 目录构建含系列小说列表的网络请求，放到 IO 之外异步执行
        viewModelScope.launch { buildToc(detail) }
        val bookmarked = favoriteActions.novelBookmarks.value[novelId] ?: (detail.is_bookmarked == true)
        _bookmarkState.value = ToggleUiState.from(bookmarked)
        favoriteActions.setNovelBookmarkState(novelId, bookmarked)
        restoreProgress(content)
    }

    /** 在线章节缺本地记录时可回退官方书签。 */
    private suspend fun restoreProgress(content: LoadedContent) {
        // 快速离开再进入时，等待上一阅读器正在提交的进度。
        val local = progressWriteMutex.withLock {
            val id = content.publication?.targetId ?: novelId
            val saved = if (id > 0) readingProgressDao.getByNovel(id, content.progressKey) else null
            val original = content.fingerprint?.let { userPreferences.documentOffset(it) }
            restoredPosition(saved, original, content.document.textLength)
        }
        val online = ReaderSource.from(content.progressKey) == ReaderSource.ONLINE
        if (online && (seekToEndRequested || local != null)) {
            // 本地已有定位，不等待网络；晚到的查询不能覆盖用户刚刚修改的书签。
            viewModelScope.launch { restoreMarker() }
        }
        val offset = when {
            seekToEndRequested -> content.document.textLength
            local != null -> local.charOffset
            online -> estimateCharFromOfficialPage(
                page = restoreMarker() ?: 1,
                textLength = content.document.textLength,
                officialPageCount = content.novel.page_count ?: 1,
            )
            else -> 0
        }
        currentCoroutineContext().ensureActive()
        progress.update(content.document, offset, atEnd = seekToEndRequested || local?.percentage == 100)
        _loadState.value = ReaderLoadState.Ready(content.novel, content.document, content.source)
    }

    /** 系列上一章「尾页」进入时置位（reader/{id}?toEnd=true）。 */
    private var seekToEndRequested = false

    fun seekToEnd() {
        if (_loadState.value !is ReaderLoadState.Ready) seekToEndRequested = true
    }

    override fun onCleared() {
        markerSync.close()
        searchSession.close()
        translationSession.stop()
    }

    private suspend fun restoreMarker(): Int? {
        if (!markerSync.active) return null
        val lookup = withTimeoutOrNull(10_000L) {
            readerResult {
                findNovelMarkerPage(novelId) { cursor ->
                    check(markerSync.active)
                    val client = readingClient
                    val owner = client.session.snapshot()
                    check(owner.generation == readerChapterCache.generation)
                    client.api.getNovelMarkers(cursor, owner)
                }
            }
        }
        if (lookup?.isSuccess != true || !markerSync.active) {
            _markerLookup.value = ReaderMarkerLookupState.FAILED
            return null
        }
        val page = lookup.getOrThrow()
        markerSync.restore(page)
        _markerLookup.value = ReaderMarkerLookupState.READY
        return page
    }

    private fun updateWatchState(seriesId: Long, watched: Boolean) {
        if (sessionCaches.current() !== readerChapterCache || _watchlistState.value.inFlight) return
        _watchlistState.value = favoriteActions.novelWatchlist.value[seriesId] ?: ToggleUiState.from(watched)
    }

    // ── 进度上报（由 UI 在翻页/滚动时调用） ──

    /** 仅接收实际翻页、滚动及显式跳转。恢复位置和窗口重排不写本地进度或远端书签。 */
    internal fun reportPosition(offset: Int, atEnd: Boolean, scrolling: Boolean) {
        val ready = _loadState.value as? ReaderLoadState.Ready ?: return
        // 翻译按实际可见段落跟随，不受原文持久化的 50 字防抖阈值影响。
        translationSession.follow(offset)
        if (!progress.update(ready.document, offset, atEnd, scrolling)) return
        scheduleProgressSave()
        if (ready.source == ReaderSource.ONLINE) {
            markerSync.schedule(officialPage(ready))
        }
    }

    private fun officialPage(ready: ReaderLoadState.Ready): Int = estimateOfficialPage(
        charOffset = progress.offset,
        textLength = ready.document.textLength,
        officialPageCount = ready.novel.page_count ?: 1,
    )

    private fun scheduleProgressSave() {
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(800.milliseconds)
            progressSnapshot()?.let { saveProgress(it) }
        }
    }

    /** 尚未就绪时返回 null：此时不得用默认偏移覆盖旧记录。 */
    private fun progressSnapshot(): (suspend () -> Unit)? {
        val ready = _loadState.value as? ReaderLoadState.Ready ?: return null
        val content = loadedContent ?: return null
        val key = content.progressKey
        val publication = content.publication
        if (content.fingerprint != null && publication == null) {
            val offset = progress.restoreOffset
            return { userPreferences.setDocumentOffset(key, offset) }
        }
        val detail = ready.novel
        val row = ReadingProgressEntity(
            novelId = publication?.targetId ?: novelId,
            seriesId = detail.series?.id ?: 0L,
            title = detail.title,
            coverUrl = detail.image_urls?.medium ?: detail.image_urls?.square_medium,
            chapterOrder = if (detail.series != null) _toc.value.indexOfFirst { it.novelId == novelId } + 1 else 0,
            charOffset = progress.offset,
            percentage = percentage.value,
            updatedAt = System.currentTimeMillis(),
            sourceKey = key,
        )
        return {
            if (publication == null) readingProgressDao.upsert(row)
            else readingProgressDao.saveSelectedBook(row, publication)
        }
    }

    private suspend fun saveProgress(snapshot: suspend () -> Unit) {
        readerResult {
            progressWriteMutex.withLock {
                // 防抖任务和离场任务均从主线程登记，避免旧快照在离场写入之后提交。
                snapshot()
            }
        }.onFailure { Log.w(TAG, "saveProgress failed", it) }
    }

    /** 离场时提交本地进度和已启用的远端书签，不随 ViewModel 销毁而取消。 */
    fun flushProgress() {
        markerSync.flush()
        saveJob?.cancel()
        // 主线程截取快照并立即登记到锁，保证顺序
        val snapshot = progressSnapshot() ?: return
        progressWriteScope.launch(start = CoroutineStart.UNDISPATCHED) {
            saveProgress(snapshot)
        }
        saveJob = null
    }

    // ── 阅读偏好写入 ──

    fun onFontSizeChange(value: Float, persist: Boolean = true) {
        if (persist) updatePref(value, { copy(fontSize = it) }) { setReaderFontSize(it) }
        else _prefs.update { it.copy(fontSize = value) }
    }
    fun onLineHeightChange(value: Float) = updatePref(value, { copy(lineHeight = it) }) { setReaderLineSpacing(it) }
    fun onFontFamilyChange(value: String) = updatePref(value, { copy(fontFamily = it) }) { setReaderFontFamily(it) }
    fun onFontWeightChange(value: Int) = updatePref(value, { copy(fontWeight = it) }) { setReaderFontWeight(it) }
    fun onParagraphIndentChange(value: Int) = updatePref(value, { copy(paragraphIndent = it) }) { setReaderParagraphIndent(it) }
    fun onParagraphSpacingChange(value: Float) = updatePref(value, { copy(paragraphSpacing = it) }) { setReaderParagraphSpacing(it) }
    fun onLetterSpacingChange(value: Float) = updatePref(value, { copy(letterSpacing = it) }) { setReaderLetterSpacing(it) }
    fun onChineseConvertChange(value: Int) = updatePref(value, { copy(chineseConvert = it) }) { setReaderChineseConvert(it) }
    fun onManualReaderThemeChange(value: ReaderThemeMode) =
        updatePref(value, { copy(readerTheme = it, followSystem = false) }) { setReaderManualTheme(it) }

    fun onPageModeChange(value: ReaderPageMode) = updatePref(value, { copy(pageMode = it) }) { setReaderPageMode(it) }
    fun onDualPageModeChange(value: ReaderDualPageMode) = updatePref(value, { copy(dualPageMode = it) }) { setReaderDualPageMode(it) }
    fun onBrightnessChange(value: Float, persist: Boolean = true) {
        if (persist) updatePref(value, { withBrightness(it) }) { setReaderBrightness(it) }
        else _prefs.update { it.withBrightness(value) }
    }
    fun onFollowSystemChange(value: Boolean) = updatePref(value, { copy(followSystem = it) }) { setReaderFollowSystem(it) }
    fun onVolumeKeyPagingChange(value: Boolean) = updatePref(value, { copy(volumeKeyPaging = it) }) { setViewerVolumeKeyPaging(it) }

    fun resetTypography() {
        viewModelScope.launch { readerResult { userPreferences.resetReaderTypography() } }
    }

    private fun mapSeriesToc(novels: List<Novel>): List<ReaderTocItem> {
        val untitled = context.getString(R.string.reader_untitled)
        return novels.map { ReaderTocItem(it.title ?: untitled, it.id, 0) }
    }

    /**
     * 系列小说展示系列内各本，非系列优先提取章节 Heading 目录，无标题时回退当前章节。
     */
    private suspend fun buildToc(detail: Novel) {
        val series = detail.series
        if (series == null || series.id <= 0L) {
            val headings = loadedContent?.document?.documentHeadings().orEmpty()
            _toc.value = headings.ifEmpty {
                listOf(
                    ReaderTocItem(
                        detail.title ?: context.getString(R.string.reader_toc_current_novel),
                        detail.id,
                        0,
                    ),
                )
            }
            return
        }
        val seriesId = series.id
        val cached = readerChapterCache.getToc(seriesId)
        if (cached != null) {
            viewModelScope.launch {
                try {
                    val page = pixivRepository.api.novelSeriesPage(seriesId)
                    page.novel_series_detail?.watchlist_added?.let { updateWatchState(seriesId, it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "refresh watch state failed", e)
                }
            }
        }
        _tocLoading.value = cached == null
        val novels = try {
            cached ?: fetchAllSeriesChapters(pixivRepository, seriesId) {
                updateWatchState(seriesId, it)
            }.also {
                if (sessionCaches.current() !== readerChapterCache) return
                readerChapterCache.putToc(seriesId, it)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "buildToc series failed", e)
            _toc.value = emptyList()
            return
        } finally {
            _tocLoading.value = false
        }
        // 会话缓存保留原始目录。过滤变化时只重新投影，并取消上一组邻章预取。
        userPreferences.feedFilter.map { it.withoutNovelLanguage() }.distinctUntilChanged().collectLatest { rules ->
            if (sessionCaches.current() !== readerChapterCache) return@collectLatest
            _toc.value = mapSeriesToc(novels.visibleChapters(rules).chapters)
            coroutineScope { preloadNeighborChapters(detail) }
        }
    }

    private fun CoroutineScope.preloadNeighborChapters(current: Novel) {
        val tocIndex = _toc.value.indexOfFirst { it.novelId == current.id }
        if (tocIndex < 0) return
        val neighbors = listOfNotNull(
            _toc.value.adjacentChapter(tocIndex, -1, pageEdge = true)?.novelId,
            _toc.value.adjacentChapter(tocIndex, 1, pageEdge = true)?.novelId,
        )
        neighbors
            .filter { it > 0L && readerChapterCache.getChapter(it) == null }
            .forEach { id ->
                launch {
                    contentLoader.load(id)
                        .onSuccess { (detail, document, current) ->
                            currentCoroutineContext().ensureActive()
                            if (detail != null && sessionCaches.current() === readerChapterCache) {
                                readerChapterCache.putChapter(
                                    id,
                                    ReaderChapterCache.Entry(detail, document),
                                    current,
                                )
                                Log.d(TAG, "preload neighbor chapter $id cached")
                            }
                        }
                        .onFailure { e ->
                            if (e is CancellationException) throw e
                            Log.w(TAG, "preload neighbor chapter $id failed", e)
                        }
                }
            }
    }

    // ── 自定义字体 / 跟随系统 ──

    // 字体路径也是排版缓存键，每次成功导入都发布新路径。
    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val old = File(_prefs.value.customFontPath)
            val path = withContext(Dispatchers.IO) {
                readerResult {
                    val dir = File(context.filesDir, "fonts").apply { mkdirs() }
                    val temp = File.createTempFile("custom_font", ".ttf", dir)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            temp.outputStream().use { input.copyTo(it) }
                        } ?: throw IllegalStateException(
                            context.getString(R.string.reader_error_font_read_failed),
                        )
                        userPreferences.setReaderCustomFontPath(temp.absolutePath)
                        temp.absolutePath
                    } catch (t: Throwable) {
                        temp.delete()
                        throw t
                    }
                }
            }
            path.onSuccess { p ->
                _prefs.update { it.copy(customFontPath = p) }
                if (old.parentFile == File(context.filesDir, "fonts") && old.name.startsWith("custom_font")) {
                    withContext(Dispatchers.IO) { old.delete() }
                }
                sendMessage(UiMessage(R.string.reader_msg_font_set))
            }.onFailure {
                Log.w(TAG, "importCustomFont failed", it)
                sendMessage(UiMessage(
                    R.string.reader_msg_font_import_failed,
                    listOf(it.message ?: "")
                ))
            }
        }
    }

    fun clearCustomFont() {
        updatePref("", { copy(customFontPath = it) }) { setReaderCustomFontPath(it) }
        trySendMessage(UiMessage(R.string.reader_msg_font_cleared))
    }

    // ── 阅读书签 / 收藏 / 追更（ToggleUiState 状态机驱动） ──

    fun toggleMark() {
        val ready = _loadState.value as? ReaderLoadState.Ready ?: return
        if (ready.source == ReaderSource.LOCAL || sessionCaches.current() !== readerChapterCache) return
        when (_markerLookup.value) {
            ReaderMarkerLookupState.CHECKING -> return
            ReaderMarkerLookupState.FAILED -> {
                _markerLookup.value = ReaderMarkerLookupState.CHECKING
                viewModelScope.launch { restoreMarker() }
                return
            }
            ReaderMarkerLookupState.READY -> Unit
        }
        runToggle(
            markerSync.state,
            R.string.reader_msg_mark_added,
            R.string.reader_msg_mark_removed,
            isCurrent = { markerSync.active },
        ) { target ->
            readerResult { markerSync.set(if (target) officialPage(ready) else null) }
        }
    }

    fun toggleBookmark() {
        if (isOffline || novelId <= 0L) return
        runToggle(
            _bookmarkState,
            CoreR.string.core_msg_bookmarked,
            CoreR.string.core_msg_unbookmarked,
        ) { favoriteActions.toggleNovelFavorite(novelId, it) }
    }

    /** 不在系列内或本地模式时忽略。 */
    fun toggleWatchlist() {
        val ready = _loadState.value as? ReaderLoadState.Ready ?: return
        if (ready.source == ReaderSource.LOCAL) return
        val seriesId = ready.novel.series?.id?.takeIf { it > 0 } ?: run {
            trySendMessage(UiMessage(R.string.reader_msg_not_in_series))
            return
        }
        runToggle(
            _watchlistState,
            R.string.reader_msg_watching_added,
            R.string.reader_msg_watching_removed,
        ) { favoriteActions.toggleNovelWatchlist(seriesId, it) }
    }

    fun dismissGestureHint() {
        viewModelScope.launch { userPreferences.updateTours(tourOwner, Tour.READER::complete) }
    }

    private companion object {
        const val TAG = "ReaderViewModel"
        val progressWriteScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val progressWriteMutex = Mutex()
        val markerWriteScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        val markerWriteMutex = Mutex()
    }
}

/** 常规异常转 Result.failure，协程取消照常上抛。 */
private inline fun <T> readerResult(action: () -> T): Result<T> = try {
    Result.success(action())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
