package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.common.launchToggle
import com.pixiv.reader.core.common.launchChange
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.ReaderEdit
import com.pixiv.reader.core.common.model.selectState
import com.pixiv.reader.core.network.novel.ChapterDirectory
import com.pixiv.reader.core.network.translate.TranslationClient
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.translateReaderChunks
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.ReadingPlace
import kotlin.reflect.KProperty1
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface ReaderLoadState {
    data object Loading : ReaderLoadState
    data object Empty : ReaderLoadState
    data class Ready(val book: Book) : ReaderLoadState
    data class Error(val cause: Exception) : ReaderLoadState
}

// 一次打开绑定一个来源和登录代次。换章时宿主替换会话，只有已登记的离场写入可以继续。
class ReaderSession<T : Any>(
    parent: CoroutineScope,
    val novelId: Long,
    val offline: Boolean,
    private val current: () -> Boolean,
    private val read: suspend (Long) -> Book?,
    private val directory: (Long) -> ChapterDirectory<T>,
    private val chapter: (T) -> ReaderTocItem,
    private val filters: Flow<FeedFilter>,
    private val restore: suspend (Book) -> ReadingPlace?,
    private val stage: (ReadingPlace, Int) -> suspend () -> Unit,
    private val writeScope: CoroutineScope,
    private val marker: ReaderMarkerSync,
    private val lookupMarker: suspend () -> Int?,
    private val markResult: suspend (Result<Boolean>) -> Unit,
    translator: TranslationClient,
    converter: ReaderDocumentConverter,
    preferences: Flow<ReaderPrefsState>,
    private val persist: (ReaderEdit) -> Unit,
    initial: ReaderPrefsState = ReaderPrefsState(),
    private val positionWrites: Mutex = Mutex(),
    private val saveDelay: Long = 800L,
    private val restoreMarkerPosition: Boolean = true,
    private val recordOnExit: Boolean = true,
    private val singleChapter: String? = null,
    private val account: () -> Boolean = current,
    private val visible: (Book) -> Boolean = { true },
    private val onFailure: (Throwable) -> Unit = {},
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val _state = MutableStateFlow<ReaderLoadState>(ReaderLoadState.Loading)
    val state = _state.asStateFlow()
    val book get() = (_state.value as? ReaderLoadState.Ready)?.book
    fun onlineWork(content: Book?): Work? {
        if (offline || novelId <= 0 || content == null) return null
        return content.work ?: Work(
            novelId, Kind.NOVEL, content.title, Creator(0, content.author), content.cover, seriesId = content.seriesId,
        )
    }

    fun online() = !offline && novelId > 0 && scope.isActive && current()

    private var loaded: Book? = null
    private var loading: Job? = null
    private var pending: Job? = null
    private var staged: (suspend () -> Unit)? = null
    private var toEnd = false
    private val changingFont = MutableStateFlow(false)
    private val sliderEdits = mutableMapOf<KProperty1<ReaderPrefsState, *>, ReaderEdit>()
    private val _prefs = MutableStateFlow(initial)
    val prefs = _prefs.asStateFlow()
    private val _display = MutableStateFlow<NovelDocument?>(null)
    val display = _display.asStateFlow()

    private val directoryState = MutableStateFlow(emptyList<ReaderTocItem>() to -1)
    val toc = directoryState.selectState { it.first }
    private val _tocLoading = MutableStateFlow(false)
    val tocLoading = _tocLoading.asStateFlow()
    private val _watched = MutableStateFlow<Boolean?>(null)
    val watched = _watched.asStateFlow()
    fun watched(series: Long, enabled: Boolean) {
        if (online() && loaded?.seriesId == series) _watched.value = enabled
    }

    private val _lookup = MutableStateFlow(ReaderMarkerLookupState.CHECKING)
    val lookup = _lookup.asStateFlow()
    val markState = marker.state.asStateFlow()
    private var awaitingMarker = false
    private val _markerJump = MutableStateFlow<Int?>(null)
    val markerJump = _markerJump.asStateFlow()
    val progress = ReaderProgress()
    @OptIn(ExperimentalCoroutinesApi::class)
    val tocIndex = directoryState.flatMapLatest { (entries, index) ->
        if (entries.firstOrNull()?.novelId == -1L) progress.visibleOffset.map { entries.headingIndexAt(it) }
        else flowOf(index)
    }.stateIn(scope, SharingStarted.Eagerly, -1)

    val search = ReaderSearchSession(scope) { book?.document }
    val translation = ReaderTranslationController(
        scope, translator.settings, { book?.document?.takeIf { current() } },
        translator::language, translator::host,
    ) { text, approved, target ->
        translateReaderChunks(text, approved.providerEnum) { translator.translate(it, target, approved) }
    }

    init {
        scope.launch {
            preferences.catch { if (it is Exception) onFailure(it) else throw it }.collect { next ->
                _prefs.update { old ->
                    val saved = when {
                        next.brightness == 1f && old.brightness < 1f -> next.copy(manualBrightness = old.brightness)
                        next.brightness == 1f && next.manualBrightness == .7f -> next.copy(manualBrightness = old.manualBrightness)
                        else -> next
                    }
                    // 之前的写入可能在拖动中回传，保留仍在预览的字段。
                    sliderEdits.values.fold(saved) { prefs, edit -> edit.apply(prefs) }
                }
            }
        }
        scope.launch {
            combine(translator.settings, prefs.map { it.appLanguage }.distinctUntilChanged()) { _, _ -> Unit }
                .collect { translation.refreshConsent() }
        }
        scope.launch {
            combine(state, prefs.map { it.chineseConvert }.distinctUntilChanged()) { value, mode ->
                (value as? ReaderLoadState.Ready)?.book?.document to mode
            }.collectLatest { (document, mode) ->
                _display.value = document
                if (document != null && mode in 1..2) {
                    // 转换失败仍显示原文，继续监听后续切换。取消则随旧模式一起结束。
                    val converted = readerResult {
                        withContext(Dispatchers.Default) { converter.convert(document, mode) { ensureActive() } }
                    }
                    currentCoroutineContext().ensureActive()
                    if (account()) converted.onSuccess { _display.value = it }.onFailure(onFailure)
                }
            }
        }
    }

    internal fun previewSlider(field: KProperty1<ReaderPrefsState, *>, change: ReaderEdit) {
        sliderEdits[field] = change
        _prefs.update(change::apply)
    }

    internal fun finishSliders() {
        if (sliderEdits.isEmpty()) return
        val edits = sliderEdits.values.toList()
        sliderEdits.clear()
        if (account()) persist { saved -> edits.fold(saved) { prefs, edit -> edit.apply(prefs) } }
    }

    fun edit(save: Boolean = true, change: ReaderEdit) {
        if (save) finishSliders()
        _prefs.update(change::apply)
        if (save) persist(change)
    }

    fun fontSize(value: Float, save: Boolean = true) = edit(save) { it.copy(fontSize = value) }
    fun brightness(value: Float, save: Boolean = true) = edit(save) { it.withBrightness(value) }

    fun editFont(finish: suspend (Result<Unit>) -> Unit, change: suspend () -> Unit) {
        changingFont.launchChange(scope, from = false, pending = true, success = false, account, finish, change)
    }

    fun load(atEnd: Boolean = toEnd) {
        if (!scope.isActive || loading?.isActive == true || book != null) return
        toEnd = atEnd
        loading = scope.launch {
            _state.value = ReaderLoadState.Loading
            try {
                // 只有恢复位置失败时复用已打开的文件，重试不再读 URI 或重建目录。
                val content = loaded ?: read(novelId)?.also {
                    ensureActive()
                    check(if (offline) account() else current())
                    loaded = it
                    scope.launch { buildDirectory(it) }
                }
                if (content == null) {
                    ensureActive()
                    if (current()) _state.value = ReaderLoadState.Empty
                    return@launch
                }
                val saved = positionWrites.withLock { restore(content) }
                ensureActive()
                check(if (offline) account() else current())
                val length = content.document.textLength
                val remote = !offline && novelId > 0L && visible(content)
                awaitingMarker = remote && saved == null && !toEnd && restoreMarkerPosition
                val offset = when {
                    toEnd -> length
                    saved != null -> saved.offset
                    else -> 0
                }
                progress.update(content.document, offset, toEnd || saved?.percentage == 100 || offset >= length && length > 0)
                _state.value = ReaderLoadState.Ready(content)
                if (remote) scope.launch lookup@{
                    val page = findMarker()
                    if (!awaitingMarker || !online() || book !== content || !visible(content)) return@lookup
                    awaitingMarker = false
                    if (page != null && page > 1 && length > 0) {
                        val anchor = estimateCharFromOfficialPage(page, length, content.work?.pageCount ?: 1)
                        progress.update(content.document, anchor, anchor >= length)
                        _markerJump.value = anchor
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                _state.value = ReaderLoadState.Error(e)
                onFailure(e)
            }
        }
    }

    // 只有卷章列表变更才查找当前分册。目录高亮、预取和进度保存共用同一份索引。
    private fun setDirectory(entries: List<ReaderTocItem>): Int {
        val index = if (entries.firstOrNull()?.novelId == -1L) -1 else entries.indexOfFirst { it.novelId == novelId }
        directoryState.value = entries to index
        return index
    }

    private suspend fun buildDirectory(content: Book) {
        if (!visible(content)) return
        val headings = content.document.documentHeadings()
        val series = content.seriesId?.takeIf { !offline && it > 0L }
        if (series == null) {
            val entries = if (offline || headings.isNotEmpty() || singleChapter == null) headings
                else listOf(ReaderTocItem(content.title.ifBlank { singleChapter }, novelId))
            setDirectory(entries)
            return
        }
        _tocLoading.value = true
        try {
            val chapters = directory(series)
            filters.map { it.withoutNovelLanguage() }.distinctUntilChanged().collectLatest { rules ->
                if (!current()) return@collectLatest
                _tocLoading.value = true
                val result = readerResult { chapters.load { rules } }
                currentCoroutineContext().ensureActive()
                _tocLoading.value = false
                if (!current()) return@collectLatest
                val visible = result.getOrElse {
                    setDirectory(headings)
                    onFailure(it)
                    return@collectLatest
                }
                visible.watched?.let { watched(series, it) }
                val entries = visible.chapters.map(chapter)
                val index = setDirectory(entries.ifEmpty { headings })
                coroutineScope {
                    for (step in listOf(-1, 1)) {
                        val id = entries.adjacentChapter(index, step, pageEdge = true)?.novelId ?: continue
                        launch {
                            if (current()) readerResult { read(id) }.onFailure(onFailure)
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (current()) setDirectory(headings)
            onFailure(e)
        } finally {
            _tocLoading.value = false
        }
    }

    private suspend fun findMarker(): Int? {
        if (!marker.active || !online()) return null
        val result = withTimeoutOrNull(10_000L) { readerResult { lookupMarker() } }
        if (!marker.active || !online()) return null
        if (result?.isSuccess != true) {
            _lookup.value = ReaderMarkerLookupState.FAILED
            return null
        }
        val page = result.getOrThrow()
        marker.restore(page)
        _lookup.value = ReaderMarkerLookupState.READY
        return page
    }

    private fun officialPage(book: Book) =
        estimateOfficialPage(progress.offset, book.document.textLength, book.work?.pageCount ?: 1)

    fun toggleMark() {
        val content = book ?: return
        if (!scope.isActive || offline || !marker.active || marker.state.value.inFlight) return
        when (_lookup.value) {
            ReaderMarkerLookupState.CHECKING -> return
            ReaderMarkerLookupState.FAILED -> {
                _lookup.value = ReaderMarkerLookupState.CHECKING
                scope.launch { findMarker() }
                return
            }
            ReaderMarkerLookupState.READY -> Unit
        }
        marker.state.launchToggle(scope, marker::active, markResult) { add ->
            marker.set(if (add) officialPage(content) else null)
        }
    }

    fun userNavigated() {
        awaitingMarker = false
        _markerJump.value = null
    }

    // 翻译跟随真实可见段落。滚动不足 50 字时目录仍会更新，但不重新排队写库。
    fun reportPosition(offset: Int, atEnd: Boolean, scrolling: Boolean) {
        val content = book ?: return
        if (!scope.isActive || !account()) return
        if (awaitingMarker && offset == 0 && !atEnd) return
        val restoring = _markerJump.value == offset && !scrolling
        userNavigated()
        translation.follow(offset)
        if (!progress.update(content.document, offset, atEnd, scrolling)) return
        if (!offline && !restoring) marker.schedule(officialPage(content))
        pending?.cancel()
        val write = snapshot(content)
        staged = write
        pending = scope.launch {
            delay(saveDelay)
            save(write)
            if (staged === write) staged = null
        }
    }

    private fun snapshot(content: Book): suspend () -> Unit {
        val order = if (content.seriesId != null) directoryState.value.second + 1 else 0
        return stage(
            ReadingPlace(novelId, content.sourceKey, progress.offset, content.title, progress.percentage.value,
                content.cover, content.seriesId ?: 0, order),
            progress.restoreOffset,
        )
    }

    private suspend fun save(write: suspend () -> Unit) {
        readerResult { positionWrites.withLock { if (account()) write() } }.onFailure(onFailure)
    }

    fun flush() {
        finishSliders()
        marker.flush()
        pending?.cancel()
        val content = book ?: return
        // 初始页尚未确认时离开，不能让零位置成为下次打开的本地进度。
        if (!account() || awaitingMarker) return
        val write = if (recordOnExit) snapshot(content) else staged ?: return
        staged = null
        // 在离场线程立即排进同一把锁；下一次打开不能越过这次提交。
        writeScope.launch(start = CoroutineStart.UNDISPATCHED) { save(write) }
    }

    fun close() {
        finishSliders()
        marker.close()
        search.close()
        translation.stop()
        scope.cancel()
    }
}

inline fun <T> readerResult(action: () -> T): Result<T> = try {
    Result.success(action())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
