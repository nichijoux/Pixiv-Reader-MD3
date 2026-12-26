package com.pixiv.reader.feature.reader.state

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.network.novel.novelDirectory
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.novel.book
import com.pixiv.reader.core.network.novel.findNovelMarkerPage
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.model.ReadingCandidate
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
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.security.MessageDigest
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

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

    private val readerChapterCache = sessionCaches.current()
    private val novelId: Long = savedStateHandle.get<Long>("novelId") ?: 0L
    private val localFormat = savedStateHandle.get<String>("format")
    private val localScope = savedStateHandle.get<String>("scope").orEmpty()
    private val resumeKey = savedStateHandle.get<String>("resumeKey")
    private val documentUri = savedStateHandle.get<String>("documentUri")
    internal val isOffline = localFormat != null || resumeKey != null || documentUri != null

    private var publication: DownloadFileRef? = null
    private var fingerprint: String? = null
    private val tourOwner = sessionRepository.activeUid.value
    val gestureHintComplete = userPreferences.tours(tourOwner)
        .map { !Tour.READER.visible(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val readingClient = pixivRepository.pixivApi
    private fun currentAccount() = sessionCaches.current() === readerChapterCache
    private fun currentConnection() = currentAccount() && pixivRepository.pixivApi === readingClient

    private val marker = ReaderMarkerSync(markerWriteScope, markerWriteMutex, current = {
        !isOffline && novelId > 0 && currentConnection()
    }) { page ->
        val owner = readingClient.session.snapshot()
        check(owner.generation == readerChapterCache.generation)
        if (page == null) readingClient.api.removeNovelMarker(novelId, owner)
        else readingClient.api.addNovelMarker(novelId, page, owner)
    }

    private val _bookmarkState = MutableStateFlow(ToggleUiState.OFF)
    val bookmarkState = _bookmarkState.asStateFlow()
    private val _watchlistState = MutableStateFlow(ToggleUiState.OFF)
    val watchlistState = _watchlistState.asStateFlow()

    internal val session = ReaderSession(
        parent = viewModelScope,
        novelId = novelId,
        offline = isOffline,
        current = ::currentConnection,
        account = ::currentAccount,
        read = ::read,
        directory = ::directory,
        chapter = { ReaderTocItem(it.title ?: context.getString(R.string.reader_untitled), it.id) },
        filters = userPreferences.feedFilter,
        restore = ::restorePosition,
        stage = ::stage,
        writeScope = progressWriteScope,
        positionWrites = progressWriteMutex,
        marker = marker,
        lookupMarker = {
            findNovelMarkerPage(novelId) { cursor ->
                check(marker.active)
                val owner = readingClient.session.snapshot()
                check(owner.generation == readerChapterCache.generation)
                readingClient.api.getNovelMarkers(cursor, owner)
            }
        },
        markResult = { result ->
            result.onSuccess { added ->
                val label = if (added) R.string.reader_msg_mark_added else R.string.reader_msg_mark_removed
                sendMessage(UiMessage(label, type = MessageType.SUCCESS))
            }.onFailure { notifyFailure(it) }
        },
        translator = translator.client,
        converter = ReaderDocumentConverter(),
        preferences = userPreferences.readerSettings,
        persist = { change ->
            viewModelScope.launch { readerResult { userPreferences.editReader(change) }.onFailure { Log.w(TAG, "editReader", it) } }
        },
        singleChapter = context.getString(R.string.reader_toc_current_novel),
        onFailure = { Log.w(TAG, "reader", it) },
    )

    init {
        viewModelScope.launch { sessionRepository.activeUid.collect { session.translation.refreshConsent() } }
        if (!isOffline) {
            observeToggle(
                session.state.map { (it as? ReaderLoadState.Ready)?.book?.seriesId },
                favoriteActions.novelWatchlist,
                _watchlistState,
            )
            viewModelScope.launch {
                favoriteActions.novelBookmarks.map { it[novelId] }.distinctUntilChanged().collect { bookmarked ->
                    if (bookmarked != null && currentAccount() && !_bookmarkState.value.inFlight) {
                        _bookmarkState.value = ToggleUiState.from(bookmarked)
                    }
                }
            }
        }
    }

    private suspend fun read(id: Long): Book? {
        if (isOffline) return openLocal()
        check(id > 0L && currentConnection())
        val cached = readerChapterCache.load(id) {
            val (detail, document, valid) = contentLoader.load(it).getOrThrow()
            if (detail == null) return@load null
            check(currentConnection())
            ReaderChapterCache.Entry(detail, document, valid)
        } ?: return null
        val novel = cached.novel
        if (id == novelId) {
            val bookmarked = favoriteActions.novelBookmarks.value[id] ?: (novel.is_bookmarked == true)
            _bookmarkState.value = ToggleUiState.from(bookmarked)
            favoriteActions.setNovelBookmarkState(id, bookmarked)
        }
        return novel.book(cached.document)
    }

    private suspend fun openLocal(): Book {
        val fallback = context.getString(R.string.reader_local_title)
        if (documentUri != null) {
            val file = openDocument(context, documentUri) ?: throw LocalFileUnavailable()
            val original = downloadEntryDao.selectedBook(context, documentUri, file.downloadFormat)
            val digest = withContext(Dispatchers.Default) { documentFingerprint(file.document) }
            publication = original
            fingerprint = digest
            val key = original?.let { localProgressKey(it.format, it.scopeKey, file.document) { digest } } ?: digest
            return Book(file.title ?: fallback, "", file.document, sourceKey = key)
        }
        if (novelId <= 0 || localFormat == null) throw LocalFileUnavailable()
        val entry = downloadEntryDao.get("novel", novelId, localFormat, localScope)
            ?.takeIf { it.hasPublishedNovel } ?: throw LocalFileUnavailable()
        val document = loadLocalDocument(context, entry) ?: throw LocalFileUnavailable()
        val key = withContext(Dispatchers.Default) { localProgressKey(localFormat, localScope, document) }
        // 旧 partial 文件可能已被另一组选章替换，不能使用过期的续读卡。
        if (resumeKey != null && key != resumeKey) throw LocalFileUnavailable()
        return Book(entry.title ?: fallback, "", document, sourceKey = key)
    }

    private class LocalFileUnavailable : Exception()

    internal fun loadError(cause: Exception): UiMessage = when {
        cause !is LocalFileUnavailable -> loadFailureMessage(
            cause, R.string.reader_error_load_failed_reason, R.string.reader_error_load_failed,
        )
        documentUri != null -> UiMessage(R.string.reader_error_open_document)
        else -> UiMessage(R.string.reader_error_local_file)
    }

    private suspend fun restorePosition(content: Book): ReadingPlace? {
        val id = publication?.targetId ?: novelId
        val saved = if (id > 0) readingProgressDao.getByNovel(id, content.sourceKey) else null
        val original = fingerprint?.let { userPreferences.documentOffset(it) }
        val row = restoredPosition(saved, original, content.document.textLength) ?: return null
        return ReadingPlace(id, content.sourceKey, row.charOffset, content.title, row.percentage)
    }

    private fun stage(place: ReadingPlace, restoreOffset: Int): suspend () -> Unit {
        val selected = publication
        if (fingerprint != null && selected == null) {
            return { userPreferences.setDocumentOffset(place.sourceKey, restoreOffset) }
        }
        val row = ReadingProgressEntity(
            novelId = selected?.targetId ?: place.novelId,
            seriesId = place.seriesId,
            title = place.title,
            coverUrl = place.coverUrl,
            chapterOrder = place.chapterOrder,
            charOffset = place.offset,
            percentage = place.percentage,
            sourceKey = place.sourceKey,
        )
        return {
            if (selected == null) readingProgressDao.upsert(row)
            else readingProgressDao.saveSelectedBook(row, selected)
        }
    }

    private fun directory(seriesId: Long): ChapterDirectory<Novel> {
        fun watched(value: Boolean) {
            if (currentConnection() && !_watchlistState.value.inFlight) {
                _watchlistState.value = favoriteActions.novelWatchlist.value[seriesId] ?: ToggleUiState.from(value)
            }
        }
        return novelDirectory {
            val cached = readerChapterCache.getToc(seriesId)
            if (cached != null) {
                viewModelScope.launch {
                    readerResult { readingClient.api.novelSeriesPage(seriesId) }
                        .onSuccess { it.novel_series_detail?.watchlist_added?.let(::watched) }
                }
            }
            val novels = cached ?: fetchAllSeriesChapters(pixivRepository, seriesId, ::watched).also {
                currentCoroutineContext().ensureActive()
                if (currentConnection()) readerChapterCache.putToc(seriesId, it)
            }
            novels
        }.also { it.reset(seriesId) }
    }

    override fun onCleared() = session.close()

    // 字体路径也是排版缓存键，每次成功导入都发布新路径。
    fun importCustomFont(uri: Uri) {
        viewModelScope.launch {
            val old = File(session.prefs.value.customFontPath)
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
            path.onSuccess {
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
        viewModelScope.launch {
            readerResult { userPreferences.setReaderCustomFontPath("") }
                .onSuccess { sendMessage(UiMessage(R.string.reader_msg_font_cleared)) }
                .onFailure { notifyFailure(it) }
        }
    }

    fun toggleBookmark() {
        if (isOffline || novelId <= 0L) return
        runToggle(
            _bookmarkState,
            CoreR.string.core_msg_bookmarked,
            CoreR.string.core_msg_unbookmarked,
            isCurrent = ::currentConnection,
        ) { favoriteActions.toggleNovelFavorite(novelId, it) }
    }

    /** 不在系列内或本地模式时忽略。 */
    fun toggleWatchlist() {
        if (isOffline) return
        val seriesId = session.book?.seriesId?.takeIf { it > 0 } ?: run {
            trySendMessage(UiMessage(R.string.reader_msg_not_in_series))
            return
        }
        runToggle(
            _watchlistState,
            R.string.reader_msg_watching_added,
            R.string.reader_msg_watching_removed,
            isCurrent = ::currentConnection,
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
