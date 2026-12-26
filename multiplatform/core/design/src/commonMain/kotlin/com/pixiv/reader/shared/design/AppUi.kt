package com.pixiv.reader.shared.design

import com.pixiv.reader.core.interaction.CommentActions
import com.pixiv.reader.core.common.download.ImageActions
import com.pixiv.reader.core.common.download.pageNumber
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.interaction.RelationControls
import com.pixiv.reader.feature.auth.LoginSession
import com.pixiv.reader.core.interaction.RemoteBlocks
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.runNotified
import com.pixiv.reader.core.common.feedbackFailure
import com.pixiv.reader.core.ui.component.feedback.messageId
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.core.interaction.InteractionVersion
import androidx.compose.runtime.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.StringResource

@Composable
fun AppUi.rememberLibraryEdits(): LibraryEdits {
    return remember(this) {
        LibraryEdits(launch = { action -> runTask(block = action) }) { message, args, action ->
            notify(AppNotice(message, MessageType.INFO, args, Res.string.action_undo, action))
        }
    }
}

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
    navigate: (Destination) -> Unit,
    back: () -> Unit,
    private val publish: (AppNotice) -> Unit,
    private val scope: CoroutineScope,
) : PageActions(back, navigate) {
    private val updates = mutableStateMapOf<String, Work>()
    private val settingsLock = Mutex()
    val localActions = LocalActions(::interactionVersion) { edit ->
        changePreferences { it.editFilters(edit) }
    }
    private val ownerGeneration = accounts.state.value.generation
    val comments = CommentActions(
        scope, catalog, ::interactionVersion, canWrite = { accounts.state.value.generation == ownerGeneration },
        retainOnClose = true,
        failed = { error, deleting ->
            failure(error, if (deleting) Res.string.core_comment_delete_failed else Res.string.core_comment_failed)
        },
        completed = { deleting ->
            message(if (deleting) Res.string.core_comment_deleted else Res.string.core_comment_published, MessageType.SUCCESS)
        },
    )
    val images = ImageActions<Work>(
        scope, current = { accounts.state.value.generation == ownerGeneration },
        submit = { work, target, _ ->
            val format = target.format.lowercase().ifEmpty { "original" }
            downloads.enqueue(work, format, pageNumber(target.scope)?.toString().orEmpty())
            true
        },
        queued = { _, _ -> message(Res.string.desktop_queue_added) },
        failed = { failure(it) },
    )

    fun downloadImage(work: Work, page: Int? = null, format: UgoiraExportFormat? = null) {
        images.download(work, work.id, work.pageCount, page, format.takeIf { work.kind == Kind.UGOIRA })
    }

    val remoteBlocks = RemoteBlocks {
        val session = accounts.state.value
        InteractionVersion(session.generation, session.connectionVersion to session.webVersion)
    }
    val relations = WorkRelations(
        ::interactionVersion, catalog, current = { accounts.state.value.generation == ownerGeneration }, limit = 512,
    )

    val controls = RelationControls(
        scope, relations, ownId = { accounts.state.value.active?.uid }, showSuccess = false,
        failure = { failure(it) }, notify = ::notify,
    )

    fun interactionVersion(): InteractionVersion {
        val session = accounts.state.value
        return InteractionVersion(session.generation, session.connectionVersion)
    }

    fun connectionCheck() = relations.connectionCheck()

    val translations: Translations
        @Composable get() {
            val session by accounts.state.collectAsState()
            return remember(catalog, session.connectionVersion) { catalog.translations }
        }

    val login = LoginSession(scope, { accounts.state.value.generation == ownerGeneration }) { error ->
        if (error is SignInFailure) when (error.problem) {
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
        } else error.feedbackFailure()?.let { Res.string.desktop_sign_in_error }
    }

    fun message(text: StringResource, type: MessageType = text.messageType()) {
        notify(AppNotice(text, type))
    }

    internal fun notify(notice: AppNotice) {
        if (accounts.state.value.generation == ownerGeneration) publish(notice)
    }

    fun failure(error: Throwable, fallback: StringResource = Res.string.desktop_failed) {
        val reason = error.feedbackFailure() ?: return
        val label = if (reason.retryable || fallback == Res.string.desktop_failed) reason.messageId() else null
        message(label ?: fallback, MessageType.ERROR)
    }

    fun signIn(block: suspend () -> Unit) {
        login.submit {
            block()
            null
        }
    }

    suspend fun completeAuthorization(link: String) {
        login.callback {
            accounts.completeAuthorization(link)
            null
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

    fun runTask(error: StringResource = Res.string.desktop_failed, block: suspend () -> Unit): Job =
        scope.launch {
            runNotified(
                current = { accounts.state.value.generation == ownerGeneration },
                onFailure = { failure(it, error) },
                action = block,
            )
        }

    fun shown(seed: Work) = relations.shown(latest(seed))

    fun latest(seed: Work): Work {
        val latest = updates[seed.key] ?: seed
        // 用户详情接口不带列表预览图。进入主页后返回时保留原卡片的缩略图和名称。
        return if (seed.kind == Kind.USER && latest !== seed) latest.copy(
            title = latest.title.ifBlank { seed.title },
            creator = latest.creator.copy(
                name = latest.creator.name.ifBlank { seed.creator.name },
                avatar = latest.creator.avatar ?: seed.creator.avatar,
            ),
            previews = seed.previews ?: latest.previews,
        ) else latest
    }

    fun update(work: Work) {
        if (updates.size >= 512 && work.key !in updates) {
            updates.keys.firstOrNull { !busy(it) }?.let { updates.remove(it) }
        }
        updates[work.key] = work
    }

    fun busy(key: String): Boolean {
        if (comments.drafts.busy(key)) return true
        val marks = relations.marks.value
        val id = key.substringAfter(':')
        return when (key.substringBefore(':')) {
            "follow" -> relations.followStates.value[id.toLongOrNull()]?.inFlight == true
            "ILLUST", "MANGA", "UGOIRA" -> marks["illust:$id"]?.busy == true
            "NOVEL" -> marks["novel:$id"]?.busy == true
            else -> marks[key]?.busy == true
        }
    }

    suspend fun changeLater(work: Work, enabled: Boolean) =
        localActions.changeLater(work) { library.changeLater(work, enabled) }

    fun bookmarkStored(work: Work, privateOnly: Boolean) {
        val known = relations.known(work)
        if (known != null) controls.bookmark(work, !known, privateOnly)
        else if (!relations.busy(work)) controls.submit {
            relations.bookmarkStored(work, privateOnly) { accounts.state.value.active != null }.getOrThrow()
        }
    }
}

val LocalApp = staticCompositionLocalOf<AppUi> { error("Missing AppUi") }
