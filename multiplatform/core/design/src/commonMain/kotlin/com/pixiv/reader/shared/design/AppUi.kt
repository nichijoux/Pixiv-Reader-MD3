package com.pixiv.reader.shared.design

import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.core.interaction.CommentDrafts
import com.pixiv.reader.core.interaction.WorkActions
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.interaction.RemoteBlocks
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.feedbackFailure
import com.pixiv.reader.core.ui.component.feedback.messageId
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.InteractionVersion
import androidx.compose.runtime.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.StringResource

@Composable
fun AppUi.rememberLibraryEdits(): LibraryEdits {
    val notices = LocalNotificationHostState.current
    val undo = stringResource(Res.string.action_undo)
    return remember(this, notices, undo) {
        LibraryEdits(launch = { action -> runTask(block = action) }) { message, args, action ->
            val text = if (args.isEmpty()) getString(message) else getString(message, *args.toTypedArray())
            notices?.show(text, NotificationType.Info, undo, action)
        }
    }
}

data class AppNotice(val text: StringResource, val type: MessageType)

// 旧桌面调用只传资源键。在解析四语文案前确定语义，不依赖翻译文本。
private fun StringResource.messageType() = when (this) {
    Res.string.desktop_failed, Res.string.reader_error_load_failed, Res.string.offline_image_missing,
    Res.string.downloads_export_links_failed, Res.string.core_msg_refresh_failed,
    Res.string.desktop_batch_remaining -> MessageType.ERROR

    Res.string.reader_msg_mark_added, Res.string.reader_msg_mark_removed, Res.string.viewer_msg_wallpaper_set,
    Res.string.me_cache_cleared, Res.string.desktop_export_done, Res.string.desktop_import_done,
    Res.string.network_saved, Res.string.desktop_registered, Res.string.card_msg_link_copied,
    Res.string.desktop_copy_ok, Res.string.desktop_queue_added, Res.string.core_msg_watching_removed,
    Res.string.core_msg_watching_added, Res.string.novel_continue_reading_cleared,
    Res.string.novel_continue_reading_removed, Res.string.core_comment_deleted,
    Res.string.desktop_batch_done -> MessageType.SUCCESS

    else -> MessageType.INFO
}

/** 草稿、操作状态和卡片覆盖值随登录代次保留。换连接后，未确认的写操作只能由用户重新发起。 */
class AppUi(
    val accounts: Accounts,
    val library: Library,
    val catalog: Catalog,
    val downloads: Downloads,
    val actions: PlatformActions,
    val navigate: (Destination) -> Unit,
    val back: () -> Unit,
    private val publish: (AppNotice) -> Unit,
    private val scope: CoroutineScope,
) {
    private val updates = mutableStateMapOf<String, Work>()
    private val creators = mutableStateMapOf<Long, Boolean>()
    private val pending = mutableStateMapOf<String, Boolean>()
    val commentDrafts = CommentDrafts(::interactionVersion)
    private val bookmarks = mutableStateMapOf<String, Boolean>()
    private val privateBookmarks = mutableStateMapOf<String, Boolean>()
    private val settingsLock = Mutex()
    val localActions = LocalActions(::interactionVersion) { edit ->
        changePreferences { it.editFilters(edit) }
    }
    private val ownerGeneration = accounts.state.value.generation
    val remoteBlocks = RemoteBlocks {
        val session = accounts.state.value
        InteractionVersion(session.generation, session.connectionVersion to session.webVersion)
    }
    private val relations = WorkRelations(
        ::interactionVersion,
        bookmark = { novel, id -> bookmarks[if (novel) "novel:$id" else "illust:$id"] },
        publish = { novel, id, value, busy ->
            val key = if (novel) "novel:$id" else "illust:$id"
            if (bookmarks.size >= 512 && key !in bookmarks) {
                bookmarks.keys.firstOrNull { it !in pending }?.let {
                    bookmarks.remove(it)
                    privateBookmarks.remove(it)
                }
            }
            bookmarks[key] = value
            if (busy) pending[key] = true else pending.remove(key)
        },
        followChanged = { id, state ->
            creators[id] = state.isOn
            val key = "follow:$id"
            if (state.inFlight) pending[key] = true else pending.remove(key)
        },
    )
    val bookmarkWrites = relations.bookmarks

    fun interactionVersion(): InteractionVersion {
        val session = accounts.state.value
        return InteractionVersion(session.generation, session.connectionVersion)
    }

    fun connectionCheck(): () -> Boolean {
        val owner = interactionVersion()
        return { owner.generation == ownerGeneration && owner == interactionVersion() }
    }

    val translations: Translations
        @Composable get() {
            val session by accounts.state.collectAsState()
            return remember(catalog, session.connectionVersion) { catalog.translations }
        }

    var signingIn by mutableStateOf(false)
        private set
    var signInError by mutableStateOf<StringResource?>(null)
        private set

    fun message(text: StringResource, type: MessageType = text.messageType()) {
        if (accounts.state.value.generation == ownerGeneration) publish(AppNotice(text, type))
    }

    fun failure(error: Throwable, fallback: StringResource = Res.string.desktop_failed) {
        val reason = error.feedbackFailure() ?: return
        val label = if (reason.retryable || fallback == Res.string.desktop_failed) reason.messageId() else null
        message(label ?: fallback, MessageType.ERROR)
    }

    fun clearSignInError() {
        signInError = null
    }

    fun signIn(block: suspend () -> Unit) {
        if (signingIn || accounts.state.value.generation != ownerGeneration) return
        signingIn = true
        clearSignInError()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SignInFailure) {
                signInError = when (e.problem) {
                    SignInProblem.CALLBACK -> Res.string.auth_desktop_callback
                    SignInProblem.NO_PENDING -> Res.string.auth_desktop_no_pending
                    SignInProblem.BROWSER -> Res.string.auth_desktop_browser
                    SignInProblem.REJECTED -> Res.string.auth_desktop_rejected
                    SignInProblem.DENIED -> Res.string.auth_desktop_denied
                    SignInProblem.RATE_LIMIT -> Res.string.auth_desktop_rate_limit
                    SignInProblem.SERVER -> Res.string.auth_desktop_server
                    SignInProblem.DNS -> Res.string.auth_desktop_dns
                    SignInProblem.TLS -> Res.string.auth_desktop_tls
                    SignInProblem.TIMEOUT -> Res.string.auth_desktop_timeout
                    SignInProblem.NETWORK -> Res.string.auth_desktop_network
                    SignInProblem.RESPONSE -> Res.string.auth_desktop_response
                    SignInProblem.SESSION -> Res.string.auth_desktop_session
                    SignInProblem.STORAGE -> Res.string.auth_desktop_storage
                }
            } catch (error: Exception) {
                if (error.feedbackFailure() != null && accounts.state.value.generation == ownerGeneration) {
                    signInError = Res.string.desktop_sign_in_error
                }
            } finally {
                signingIn = false
            }
        }
    }

    suspend fun changePreferences(transform: (Preferences) -> Preferences) {
        settingsLock.withLock {
            if (accounts.state.value.generation != ownerGeneration) throw CancellationException("Session changed")
            val previous = library.preferences.value
            val next = transform(previous)
            if (next == previous) return
            val networkChanged = next.networkForm() != previous.networkForm()
            if (networkChanged) actions.validateNetwork(next)
            library.save(next)
            if (networkChanged || next.language != previous.language) {
                accounts.applyNetwork(library.preferences.value, ownerGeneration)
            }
        }
    }

    fun completeTour(tour: Tour) {
        runTask { changePreferences { it.copy(seenTours = tour.complete(it.seenTours)) } }
    }

    fun draft(key: String) = commentDrafts.read(key)

    fun editDraft(key: String, value: String) = commentDrafts.edit(key, value)

    private fun SessionState.requireCurrent() {
        val active = this@AppUi.accounts.state.value
        if (active.generation != generation || active.connectionVersion != connectionVersion) {
            throw CancellationException("Connection changed")
        }
    }

    fun postComment(work: Work, target: Long, stamp: Long?, success: (Boolean) -> Unit) {
        if ((!work.isImage && !work.isNovel) || work.id <= 0L || accounts.state.value.generation != ownerGeneration) return
        commentDrafts.post(scope, work.key, target, stamp, send = { text, parent, sticker ->
            catalog.post(work, text, parent, sticker)
        }, failed = { failure(it, Res.string.core_comment_failed) }) { consumed ->
            success(consumed)
            message(Res.string.core_comment_published, MessageType.SUCCESS)
        }
    }

    fun runTask(error: StringResource = Res.string.desktop_failed, block: suspend () -> Unit): Job =
        scope.launch {
            // 切号通知可能比 Compose 销毁旧页面更早到达，丢弃仍在 UI 调度队列中的旧操作。
            if (accounts.state.value.generation != ownerGeneration) return@launch
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(e, error)
            }
        }

    fun shown(seed: Work): Work {
        val latest = updates[seed.key] ?: seed
        // 用户详情接口不带列表预览图。进入主页后返回时保留原卡片的缩略图和名称。
        val work = if (seed.kind == Kind.USER && latest !== seed) latest.copy(
            title = latest.title.ifBlank { seed.title },
            creator = latest.creator.copy(
                name = latest.creator.name.ifBlank { seed.creator.name },
                avatar = latest.creator.avatar ?: seed.creator.avatar,
            ),
            previews = seed.previews ?: latest.previews,
        ) else latest
        val follow = creators[work.creator.id]
        val bookmarked = if (work.isNovel || work.isImage) bookmarks[work.blockKey] else null
        if (follow == null && bookmarked == null) return work
        return work.copy(
            creator = if (follow == null) work.creator else work.creator.copy(followed = follow),
            bookmarked = bookmarked ?: work.bookmarked,
        )
    }

    fun update(work: Work) {
        if (updates.size >= 512 && work.key !in updates) {
            updates.keys.firstOrNull { !busy(it) }?.let { updates.remove(it) }
        }
        updates[work.key] = work
    }

    fun busy(key: String): Boolean {
        if (key in pending || commentDrafts.busy(key)) return true
        if (pending.isEmpty()) return false
        return when (key.substringBefore(':')) {
            "ILLUST", "MANGA", "UGOIRA" -> "illust:${key.substringAfter(':')}" in pending
            "NOVEL" -> "novel:${key.substringAfter(':')}" in pending
            else -> false
        }
    }

    fun busy(work: Work) = busy(work.blockKey) || busy("lookup:${work.blockKey}")

    fun knownBookmark(work: Work) = work.blockKey in bookmarks

    fun menuActions(work: Work, localOnly: Boolean): WorkActions? {
        val type = when {
            work.isNovel -> "novel"
            work.isImage -> "illust"
            else -> return null
        }
        return WorkActions.forWork(type, work.id, localOnly, signedIn = accounts.state.value.active != null)
    }

    suspend fun changeLater(work: Work, enabled: Boolean): LocalResult? =
        localActions.change("later:${work.blockKey}") {
            val restore = library.changeLater(work, enabled) ?: return@change null
            LocalResult(undo = restore)
        }

    fun bookmarkStored(work: Work, privateOnly: Boolean) {
        if (knownBookmark(work)) {
            bookmark(work, !shown(work).bookmarked, privateOnly)
            return
        }
        if (busy(work)) return
        val key = "lookup:${work.blockKey}"
        writeRelation {
            pending[key] = true
            try {
                var details: BookmarkDetails? = null
                relations.bookmarkStored(
                    work.id, work.isNovel, signedIn = { accounts.state.value.active != null },
                    lookup = { catalog.bookmarkDetails(work).also { details = it }.bookmarked },
                    onKnown = { privateBookmarks[work.blockKey] = details?.privateOnly == true },
                ) { saveBookmark(work, true, privateOnly, emptyList()) }.getOrThrow()
            } finally {
                pending.remove(key)
            }
        }
    }

    fun privateBookmark(work: Work) = work.bookmarked && privateBookmarks[work.blockKey] == true

    suspend fun loadBookmarkPrivacy(work: Work) {
        val key = work.blockKey
        if (!work.bookmarked || busy(key) || key in privateBookmarks) return
        val session = accounts.state.value
        try {
            val privacy = catalog.bookmarkDetails(work).privateOnly
            session.requireCurrent()
            if (!busy(key) && key !in privateBookmarks && shown(work).bookmarked) privateBookmarks[key] = privacy
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 可见性读取失败不影响详情区展示。
        }
    }

    fun bookmark(seed: Work, value: Boolean, privateOnly: Boolean = false, tags: List<String> = emptyList()) {
        if (!busy(seed)) writeRelation { saveBookmark(seed, value, privateOnly, tags) }
    }

    private fun writeRelation(block: suspend () -> Unit) {
        val owner = interactionVersion()
        if (owner.generation != ownerGeneration) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                block()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (owner == interactionVersion()) failure(error)
            }
        }
    }

    suspend fun saveBookmark(seed: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
        val work = shown(seed)
        val key = work.blockKey
        val session = accounts.state.value
        if (session.generation != ownerGeneration) throw CancellationException("Session changed")
        relations.save(work.id, work.isNovel, value, BookmarkDraft(privateOnly, tags),
            previous = { shown(seed).bookmarked },
        ) { catalog.bookmark(work, value, privateOnly, tags) }.getOrThrow()
        session.requireCurrent()
        if (value) privateBookmarks[key] = privateOnly else privateBookmarks.remove(key)
    }

    fun follow(creator: Creator, privateOnly: Boolean = false) {
        val id = creator.id
        if (id <= 0L || id == accounts.state.value.active?.uid || busy("follow:$id")) return
        val previous = creators[id] ?: creator.followed
        if (privateOnly && previous) return
        writeRelation {
            relations.follows.change(id, !previous, privateOnly) {
                catalog.follow(id, !previous, privateOnly)
            }.getOrThrow()
        }
    }

    private fun watchlist(novel: Boolean) = relations.watchlist(novel)

    fun watchStates(novel: Boolean) = watchlist(novel).states

    @Composable
    fun watchState(id: Long?, novel: Boolean, initial: Boolean = false): ToggleUiState {
        val states by watchStates(novel).collectAsState()
        return states[id] ?: ToggleUiState.from(initial)
    }

    fun watch(id: Long, novel: Boolean, enabled: Boolean, onSuccess: () -> Unit = {}) {
        val changes = watchlist(novel)
        val current = changes.states.value[id]
        if (id <= 0L || current?.inFlight == true || current?.isOn == enabled) return
        writeRelation {
            changes.change(id, enabled) { catalog.watch(id, novel, enabled) }.getOrThrow()
            onSuccess()
        }
    }

    fun watchUndo(id: Long, novel: Boolean) = watchlist(novel).undoRemoval(id)

    fun resetWatchUndo(novel: Boolean) = watchlist(novel).undo.clear()
}

val LocalApp = staticCompositionLocalOf<AppUi> { error("Missing AppUi") }
