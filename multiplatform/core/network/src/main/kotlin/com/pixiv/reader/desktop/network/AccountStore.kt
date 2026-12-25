package com.pixiv.reader.desktop.network

import com.google.gson.Gson
import com.pixiv.api.auth.SessionStore
import com.pixiv.reader.core.network.session.LoginAttempts
import com.pixiv.reader.core.network.session.PendingLogin
import com.pixiv.api.model.AccountResponse
import java.nio.file.Files
import java.nio.file.Path

/** 一个原子快照保存账号和未完成的登录。普通偏好、备份和下载表都不接触登录信息。 */
internal class AccountStore(
    private val storage: SecretStorage?,
    private val invalid: Path,
    private val now: () -> Long = System::currentTimeMillis,
) : SessionStore {
    private data class Book(
        val active: Long = 0,
        val saved: List<AccountResponse> = emptyList(),
        val pending: PendingLogin? = null,
        val cookies: Map<Long, String> = emptyMap(),
        val fanbox: Map<Long, String> = emptyMap(),
        val sourceKeys: Map<Long, String> = emptyMap(),
        val translations: Map<Long, String> = emptyMap(),
    )

    private val gson = Gson()
    @Volatile private var backend = storage
    val persistent get() = backend != null
    private var book = try {
        val bytes = if (Files.exists(invalid)) null else backend?.read()
        bytes?.let { gson.fromJson(it.toString(Charsets.UTF_8), Book::class.java) }?.also { state ->
            require(state.saved.all { (it.user?.id ?: 0) > 0 && !it.refresh_token.isNullOrBlank() &&
                !it.access_token.isNullOrBlank() })
        } ?: Book()
    } catch (_: Exception) {
        backend = null
        Book()
    } catch (_: LinkageError) {
        backend = null
        Book()
    }

    @Synchronized override fun loadAccount() = book.saved.firstOrNull { it.user?.id == book.active }
    @Synchronized override fun loadAccounts() = book.saved.toList()
    @Synchronized override fun getCookie() = book.cookies[book.active].orEmpty()
    @Synchronized fun fanboxCookie() = book.fanbox[book.active].orEmpty()

    @Synchronized override fun saveAccount(account: AccountResponse) {
        val id = requireNotNull(account.user?.id)
        require(id > 0 && !account.access_token.isNullOrBlank() && !account.refresh_token.isNullOrBlank())
        commit(book.copy(active = id, saved = listOf(account) + book.saved.filterNot { it.user?.id == id }))
    }

    @Synchronized fun saveCookie(value: String, fanbox: Boolean) {
        val uid = book.active
        require(uid > 0 && value.length <= 16384 && value.none { it.isISOControl() })
        fun Map<Long, String>.updated() = if (value.isBlank()) minus(uid) else plus(uid to value)
        commit(if (fanbox) book.copy(fanbox = book.fanbox.updated()) else book.copy(cookies = book.cookies.updated()))
    }

    @Synchronized fun translation(uid: Long): String? =
        if (uid > 0 && uid == book.active) book.translations[uid] else null

    @Synchronized fun saveTranslation(uid: Long, value: String) {
        require(uid > 0 && uid == book.active)
        commit(book.copy(translations = book.translations + (uid to value)))
    }

    @Synchronized fun sourceKey(uid: Long) =
        if (uid > 0 && uid == book.active) book.sourceKeys[uid].orEmpty() else ""

    @Synchronized fun saveSourceKey(uid: Long, value: String) {
        require(uid > 0 && uid == book.active && value.length <= 512 && value.none { it.isISOControl() })
        val updated = if (value.isBlank()) book.sourceKeys - uid else book.sourceKeys + (uid to value.trim())
        commit(book.copy(sourceKeys = updated))
    }

    @Synchronized override fun clear() {
        val uid = book.active
        commit(Book(saved = book.saved.filterNot { it.user?.id == uid },
            cookies = book.cookies - uid, fanbox = book.fanbox - uid, sourceKeys = book.sourceKeys - uid,
            translations = book.translations - uid))
    }

    val attempts = LoginAttempts(this, { book.pending }, { next ->
        if (next != null || book.pending != null) commit(book.copy(pending = next))
    }, now)

    fun begin(verifier: String?) = if (verifier == null) attempts.cancel() else attempts.begin(verifier)

    fun consume(): String? = attempts.take()?.verifier

    private fun commit(value: Book) {
        book = value
        val vault = backend ?: return
        try {
            vault.write(gson.toJson(value).toByteArray())
            Files.deleteIfExists(invalid)
        } catch (_: Exception) {
            disablePersistence()
        } catch (_: LinkageError) {
            disablePersistence()
        }
    }

    // 系统密钥环在退出或切号时被锁定，不应在下一次启动时恢复过期账号。
    private fun disablePersistence() {
        backend = null
        Files.write(invalid, byteArrayOf())
    }
}
