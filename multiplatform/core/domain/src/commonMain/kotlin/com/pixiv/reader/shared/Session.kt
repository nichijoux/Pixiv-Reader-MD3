package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.LocalFilters
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.ReaderTypography
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.common.download.DownloadRow
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.common.download.novelExports
import com.pixiv.reader.core.common.download.downloadFormat
import com.pixiv.reader.core.common.media.LocalImagePages
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.network.session.NetworkProbeResult
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.update.ReleaseArchive
import kotlinx.coroutines.flow.StateFlow

data class Identity(val uid: Long, val name: String, val avatar: String? = null)
data class SessionState(
    val active: Identity? = null,
    val accounts: List<Identity> = emptyList(),
    val generation: Long = 0,
    val persistent: Boolean = false,
    val connectionVersion: Long = 0,
    val webVersion: Long = 0,
    val fanboxVersion: Long = 0,
)

interface FirstRunConsent {
    val accepted: StateFlow<Boolean>
    suspend fun accept()
}

enum class SignInProblem {
    CALLBACK, NO_PENDING, BROWSER, REJECTED, DENIED, RATE_LIMIT, SERVER,
    DNS, TLS, TIMEOUT, NETWORK, RESPONSE, SESSION, STORAGE,
}

class SignInFailure(val problem: SignInProblem) : Exception(problem.name)

interface Accounts {
    val state: StateFlow<SessionState>
    suspend fun authorize(create: Boolean = false)
    suspend fun loginWithToken(token: String)
    suspend fun completeAuthorization(callback: String)
    fun sourceKey(uid: Long): String
    suspend fun saveSourceKey(uid: Long, value: String)
    suspend fun setWebCookie(value: String, fanbox: Boolean)
    fun applyNetwork(preferences: Preferences, generation: Long = state.value.generation)
    suspend fun activate(uid: Long)
    suspend fun logout()
}

data class Preferences(
    val theme: String = "system",
    val language: String = "system",
    val colorful: Boolean = false,
    val hideAdult: Boolean = true,
    val hideAi: Boolean = false,
    val columns: Int = 0,
    val compact: Boolean = false,
    val originalQuality: Boolean = false,
    val privateFavorites: Boolean = false,
    val mutedTags: List<String> = emptyList(),
    val blockedUsers: List<Long> = emptyList(),
    val spamFilter: Boolean = true,
    val mirror: String = "",
    val proxyHost: String = "",
    val proxyPort: Int = 0,
    val socks: Boolean = false,
    val readerSize: Int = ReaderTypography.SIZE,
    val readerTheme: Int = 1,
    val readerMode: Int = 0,
    val dualPage: Boolean = true,
    val lineSpacing: Float = ReaderTypography.LINE,
    val letterSpacing: Float = ReaderTypography.LETTER,
    val convert: Int = 0,
    val fontFamily: String = ReaderTypography.FAMILY,
    val scale: Float = 1f,
    val outputFolder: String = "",
    val authorFolders: Boolean = true,
    val fileTemplate: String = "",
    val novelFileTemplate: String = NovelFileNameTemplate.DEFAULT_SINGLE,
    val seriesFileTemplate: String = NovelFileNameTemplate.DEFAULT_SERIES,
    val imageCacheLimit: Int = 0,
    val clipboardLinkPrompt: Boolean = false,
    val autoWallpaper: Boolean = false,
    val wallpaperSource: Int = 0,
    val wallpaperInterval: Int = 2,
    val wallpaperUnmetered: Boolean = true,
    val lastWallpaperId: Long = 0L,
    val lastWallpaperTime: Long = 0L,
    val seenTours: Set<String> = emptySet(),
    val blockedWorks: Set<String> = emptySet(),
    val portraitColumns: Int? = null,
    val bottomNavBarStyle: Int = 0,
    val fontFollowsSystem: Boolean? = null,
    val thumbQuality: Int = 0,
    val originalWifiOnly: Boolean = false,
    val doubleTapBookmark: Boolean = true,
    val viewerOrientation: Int = 0,
    val viewerTapPaging: Boolean = false,
    val novelDefaultTab: Int = 0,
    val novelDefaultLanguage: Int = 0,
    val followSortMode: Int = 0,
    val readerDualMode: Int? = null,
    val readerWeight: Int = ReaderTypography.WEIGHT,
    val readerIndent: Int = ReaderTypography.INDENT,
    val paragraphSpacing: Float = ReaderTypography.PARAGRAPH,
    val readerBrightness: Float = 1f,
    val readerManualBrightness: Float = 0.7f,
    val readerFollowSystem: Boolean = false,
    val commentFilterRules: List<String> = emptyList(),
    val blockedNames: Map<Long, String> = emptyMap(),
    // v1 可携带的范围比桌面控件大。仅为本机无法原样表示的值保留导入原值。
    val importedScale: Float? = null,
    val importedReaderSize: Float? = null,
    val importedLineSpacing: Float? = null,
) {
    fun networkForm() = NetworkForm(
        imageHost = mirror,
        proxyMode = when {
            proxyHost.isBlank() -> "system"
            socks -> "socks"
            else -> "http"
        },
        proxyHost = proxyHost,
        proxyPort = proxyPort.takeIf { it > 0 }?.toString().orEmpty(),
    )

    fun withNetwork(form: NetworkForm): Preferences {
        val draft = form.normalized()
        return copy(
            proxyHost = draft.proxyHost,
            proxyPort = draft.proxyPort.toIntOrNull() ?: 0,
            socks = draft.proxyMode == "socks",
            mirror = draft.imageHost,
        )
    }

    fun editFilters(edit: (LocalFilters) -> LocalFilters): Preferences {
        val before = LocalFilters(blockedWorks, blockedUsers.associateWith { blockedNames[it].orEmpty() },
            mutedTags, commentFilterRules)
        val after = edit(before)
        return if (after == before) this else copy(
            blockedWorks = after.works,
            blockedUsers = if (after.users == before.users) blockedUsers else after.users.keys.toList(),
            blockedNames = if (after.users == before.users) blockedNames else after.users,
            mutedTags = after.tags,
            commentFilterRules = after.commentRules,
        )
    }

    // 旧桌面版只有一个列数和一个字号倍率。未显式改过时沿用当时的显示效果。
    val effectiveDualMode get() = readerDualMode ?: if (dualPage) 3 else 0
    val effectivePortraitColumns get() = portraitColumns ?: columns
    val useSystemFontScale get() = fontFollowsSystem ?: (scale == 1f)
    val themeMode get() = ThemeMode.fromName(theme)
    val detailQuality get() = when {
        originalQuality -> DetailImageQuality.ORIGINAL
        originalWifiOnly -> DetailImageQuality.ORIGINAL_WIFI
        else -> DetailImageQuality.LARGE
    }

    fun imageDisplay(unmetered: Boolean) = IllustDisplayConfig(
        portraitColumns = effectivePortraitColumns,
        landscapeColumns = columns,
        compactCard = compact,
        thumbQuality = ThumbImageQuality.from(thumbQuality),
        detailQuality = detailQuality,
        isUnmeteredNetwork = unmetered,
        doubleTapBookmark = doubleTapBookmark,
    )
}

data class ReadingPlace(
    val novelId: Long,
    val sourceKey: String,
    val offset: Int,
    val title: String,
    val percentage: Int = 0,
    val coverUrl: String? = null,
    val seriesId: Long = 0,
    val chapterOrder: Int = 0,
)

class RemovedCards(val count: Int, val restore: suspend () -> Unit)

interface Library {
    val preferences: StateFlow<Preferences>
    val appearanceReady: StateFlow<Boolean>
    suspend fun finishAppearance(theme: String?, language: String?)
    val changed: StateFlow<Long>
    suspend fun save(settings: Preferences)
    suspend fun restore(query: Query, rules: FeedFilter = preferences.value.feedFilter(query)): Page<Work>?
    suspend fun snapshot(query: Query, content: Page<Work>, rules: FeedFilter = preferences.value.feedFilter(query))
    suspend fun list(query: Query, cursor: String?): Page<Work>
    suspend fun clearStored(query: Query): RemovedCards
    suspend fun remember(work: Work, later: Boolean = false)
    suspend fun changeLater(work: Work, enabled: Boolean): (suspend () -> Unit)?
    suspend fun isLater(work: Work): Boolean
    suspend fun markSearch(word: String)
    suspend fun recentSearches(): List<String>
    suspend fun removeSearch(word: String)
    suspend fun clearSearches()
    suspend fun savedSearches(): List<Query>
    suspend fun setSearchSaved(query: Query, saved: Boolean)
    fun savePosition(place: ReadingPlace)
    fun savePosition(id: Long, source: String, position: Int, title: String) =
        savePosition(ReadingPlace(id, source, position, title))
    suspend fun recentReading(): List<ReadingPlace>
    suspend fun readingPlace(id: Long, source: String): ReadingPlace?
    suspend fun removePosition(id: Long, source: String)
    suspend fun clearOnlinePositions()
    suspend fun flushPositions()
    suspend fun position(id: Long, source: String): Int = readingPlace(id, source)?.offset ?: 0
    suspend fun clearHistory()
    suspend fun previewBytes(): Long
    suspend fun storageUsage(): StorageUsage
    suspend fun clearCache()
    suspend fun cleanUnused(confirmed: StorageUsage? = null): Long
}

data class DownloadKey(val type: String, val id: Long, val format: String, val scope: String = "") {
    val imageSource: String get() = "image:$type:$format:$scope"
}

val DownloadKey.target: DownloadTarget get() {
    val animation = type == "illust" && format != "original"
    val range = if (type == "illust" && scope.isNotEmpty()) "page:$scope" else scope
    return DownloadTarget(if (animation) "ugoira" else type, id, downloadFormat(format), range)
}

fun List<Chapter>.chapterScope() = joinToString(",", prefix = "chapters:") { it.id.toString() }

fun List<Download>.exportsFor(novelId: Long?, seriesId: Long?) =
    novelExports(novelId, seriesId, this, { row ->
        if (row.key.id == novelId || row.key.id == seriesId) row.key.target else null
    }, Download::state)

val novelFormats = setOf("pixiv", "txt", "md", "epub", "docx", "pdf")

fun Download.validTarget(): Boolean =
    key.id == work.id && key.target.supported && when (key.type) {
        "novel" -> work.isNovel && chapters == null && key.scope.isEmpty() && key.format in novelFormats
        "series" -> work.isNovel && work.seriesId == key.id && chapters != null && key.format in novelFormats
        "illust" -> work.isImage && when (key.format) {
            "original" -> key.scope.isEmpty() || key.scope.toIntOrNull()?.let { it in 0 until work.pageCount } == true
            "zip", "mp4", "gif" -> work.kind == Kind.UGOIRA && key.scope.isEmpty()
            else -> false
        }
        else -> false
    }

fun Download.managedBy(batches: List<BatchProgress>): Boolean = batchId != null &&
    (DownloadStatus.read(state)?.active == true || batches.any { it.id == batchId && it.isActive })

fun Download.downloadRow(batches: List<BatchProgress>) =
    DownloadRow(key.target, state, managedBy(batches), DownloadStatus.read(state) != DownloadStatus.FAILED || validTarget())

data class DownloadPage(val key: DownloadKey, val index: Int, val owner: Long? = null)

fun Download.imagePages(): LocalImagePages {
    val single = key.scope.isNotEmpty()
    val selected = key.scope.toIntOrNull()
    val numbers = when {
        state != "done" || !work.isImage || key.format != "original" || key.type != "illust" || key.id != work.id ->
            emptyList()
        single -> if (selected != null && selected in 0 until work.pageCount &&
            files.size == 1 && files.first().isNotBlank()
        ) listOf(selected + 1) else emptyList()
        else -> files.mapIndexedNotNull { index, file -> (index + 1).takeIf { file.isNotBlank() } }
    }
    return LocalImagePages(numbers, work.pageCount, single)
}

data class Download(
    val key: DownloadKey,
    val work: Work,
    val owner: Long,
    val state: String,
    val progress: Float,
    val files: List<String> = emptyList(),
    val staging: String? = null,
    val chapters: List<Chapter>? = null,
    val batchId: Long? = null,
)

/** 只在账号自己的队列中保存。扫描完整后再开始写文件，中断时不会把半份目录当作全部。 */
data class AuthorBatch(
    val owner: Long,
    val options: UserBatchOptions,
    val progress: BatchProgress,
    val scanned: Boolean = false,
    val remaining: List<Work> = emptyList(),
    val failed: List<Work> = emptyList(),
)

interface QueueStore {
    suspend fun batches(): List<AuthorBatch>
    suspend fun putBatch(batch: AuthorBatch)
    suspend fun removeBatch(id: Long)
    suspend fun queue(): List<Download>
    suspend fun put(download: Download)
    suspend fun remove(key: DownloadKey)
}

interface Downloads {
    val batches: StateFlow<List<BatchProgress>>
    suspend fun startBatch(user: AuthorInfo, options: UserBatchOptions)
    suspend fun cancelBatch(id: Long)
    suspend fun retryBatch(id: Long)
    suspend fun dismissBatch(id: Long)
    val entries: StateFlow<List<Download>>
    suspend fun enqueue(work: Work, format: String, scope: String = "")
    suspend fun enqueueSeries(work: Work, format: String, chapters: List<Chapter>, complete: Boolean)
    suspend fun retry(key: DownloadKey, expected: Download? = null)
    suspend fun cancel(key: DownloadKey, expected: Download? = null)
    suspend fun forget(key: DownloadKey, expected: Download? = null)
}

interface PlatformActions {
    val version: String get() = ""
    suspend fun changelog(): ReleaseArchive
    fun portraitDisplay(): Boolean
    suspend fun isUnmetered(): Boolean = false
    fun compareUserNames(a: String, b: String): Int = a.compareTo(b, ignoreCase = true)
    fun count(value: Int): String
    fun novelCount(value: Int): String = count(value)
    fun fileSize(bytes: Long): String
    fun validateNetwork(prefs: Preferences)
    suspend fun probe(prefs: Preferences): List<NetworkProbeResult>
    fun imageSearchLinks(url: String): Pair<String, String>
    fun parseLink(text: String): com.pixiv.reader.core.common.parse.PixivLink?
    fun dateRange(bucket: String?): Pair<String?, String?>?
    fun resolveLink(text: String): Destination?
    suspend fun enableProtocol(): Boolean
    fun openLink(url: String)
    fun openFile(path: String)
    fun copy(text: String)
    suspend fun clipboardLink(): com.pixiv.reader.core.common.parse.PixivLink?
    val defaultOutput: String
    suspend fun chooseFolder(): String?
    suspend fun chooseDocument(): Destination.Reader?
    suspend fun chooseImage(): SearchImage?
    suspend fun exportLinks(text: String): Boolean
    suspend fun exportBackup(): Boolean
    suspend fun chooseBackup(): (suspend () -> Unit)?
}
