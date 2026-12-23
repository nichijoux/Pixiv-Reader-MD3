package com.pixiv.reader.shared.design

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

/** 页面只接触宿主交给当前账号的能力。重建会话时，作用域、在途写操作和卡片覆盖值一起失效。 */
class AppUi(
    val accounts: Accounts,
    val library: Library,
    val catalog: Catalog,
    val downloads: Downloads,
    val actions: PlatformActions,
    val navigate: (Destination) -> Unit,
    val back: () -> Unit,
    val message: (StringResource) -> Unit,
    private val scope: CoroutineScope,
) {
    private val updates = mutableStateMapOf<String, Work>()
    private val creators = mutableStateMapOf<Long, Boolean>()
    private val pending = mutableStateMapOf<String, Boolean>()
    private val drafts = mutableStateMapOf<String, String>()
    private val privateBookmarks = mutableStateMapOf<String, Boolean>()
    private val settingsLock = Mutex()

    var signingIn by mutableStateOf(false)
        private set
    var signInError by mutableStateOf<StringResource?>(null)
        private set

    fun clearSignInError() {
        signInError = null
    }

    fun signIn(block: suspend () -> Unit) {
        if (signingIn) return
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
            } catch (_: Exception) {
                signInError = Res.string.desktop_sign_in_error
            } finally {
                signingIn = false
            }
        }
    }

    suspend fun changePreferences(transform: (Preferences) -> Preferences) {
        settingsLock.withLock { library.save(transform(library.preferences.value)) }
    }

    fun completeTour(name: String) {
        runTask { changePreferences { it.copy(seenTours = it.seenTours + name) } }
    }

    fun draft(key: String) = drafts[key].orEmpty()

    fun editDraft(key: String, value: String) {
        if (value.isEmpty()) drafts.remove(key) else drafts[key] = value
    }

    fun postComment(work: Work, target: Long, stamp: Long?, success: () -> Unit) {
        val key = "comment:${work.key}:$target"
        val draft = this.draft(key)
        if (busy(key) || draft.isBlank() && stamp == null) return
        pending[key] = true
        runTask(Res.string.core_comment_failed) {
            try {
                catalog.post(work, if (stamp == null) draft.trim() else "", target.takeIf { it > 0 }, stamp)
                if (drafts[key] == draft && stamp == null) drafts.remove(key)
                success()
                message(Res.string.core_comment_published)
            } finally {
                pending.remove(key)
            }
        }
    }

    fun runTask(error: StringResource = Res.string.desktop_failed, block: suspend () -> Unit): Job =
        scope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message(error)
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
        val follow = creators[work.creator.id] ?: return work
        return work.copy(creator = work.creator.copy(followed = follow))
    }

    fun update(work: Work) {
        if (work.key in pending) return
        if (updates.size >= 512 && work.key !in updates) {
            updates.keys.firstOrNull { it !in pending }?.let { updates.remove(it); privateBookmarks.remove(it) }
        }
        updates[work.key] = work
    }

    fun busy(key: String) = key in pending

    fun privateBookmark(work: Work) = work.bookmarked && privateBookmarks[work.key] == true

    suspend fun loadBookmarkPrivacy(work: Work) {
        val key = work.key
        if (!work.bookmarked || busy(key) || key in privateBookmarks) return
        try {
            val privacy = catalog.bookmarkDetails(work).privateOnly
            if (!busy(key) && key !in privateBookmarks && shown(work).bookmarked) privateBookmarks[key] = privacy
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            // 可见性读取失败不影响详情区展示。
        }
    }

    fun bookmark(seed: Work, value: Boolean, privateOnly: Boolean = false, tags: List<String> = emptyList()) {
        if (busy(seed.key)) return
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                saveBookmark(seed, value, privateOnly, tags)
            } catch (e: CancellationException) { throw e } catch (_: Exception) {
                message(Res.string.desktop_failed)
            }
        }
    }

    suspend fun saveBookmark(seed: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
        val work = shown(seed)
        check(!busy(work.key))
        update(work.copy(bookmarked = value))
        pending[work.key] = true
        try {
            catalog.bookmark(work, value, privateOnly, tags)
            if (value) privateBookmarks[work.key] = privateOnly else privateBookmarks.remove(work.key)
        } catch (e: Exception) {
            updates[work.key] = work
            throw e
        } finally {
            pending.remove(work.key)
        }
    }

    fun follow(creator: Creator, privateOnly: Boolean = false) {
        val key = "follow:${creator.id}"
        if (busy(key)) return
        pending[key] = true
        val next = !creator.followed
        creators[creator.id] = next
        runTask {
            try {
                catalog.follow(creator.id, next, privateOnly)
            } catch (e: Exception) {
                creators[creator.id] = creator.followed
                throw e
            } finally {
                pending.remove(key)
            }
        }
    }
}

val LocalApp = staticCompositionLocalOf<AppUi> { error("Missing AppUi") }
