package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthResult
import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User

private val accountJson = Gson()

// 登录和桌面密钥库需要完整凭据。Android 单账号旧存档仍按原规则读取。
fun AccountResponse?.hasLoginCredentials() =
    this != null && (user?.id ?: 0L) > 0L && !access_token.isNullOrBlank() && !refresh_token.isNullOrBlank()

internal fun PixivOAuthResult.Success.account(): AccountResponse? = try {
    accountJson.fromJson(rawBody, AccountResponse::class.java)?.takeIf { it.hasLoginCredentials() }
} catch (_: JsonParseException) {
    null
}

class SessionSnapshot internal constructor(val account: AccountResponse?, val generation: Long) {
    val bearer: String get() = account?.access_token?.let { "Bearer $it" }.orEmpty()
}

interface SessionManager {

    val isLoggedIn: Boolean

    val loggedInUid: Long

    val currentUser: AccountResponse?

    val isPremium: Boolean

    /** 不含 "Bearer " 前缀；未登录抛异常。 */
    fun accessToken(): String

    /** 未登录返回空串：拦截器依赖它而不是抛异常。 */
    fun bearerTokenOrEmpty(): String

    fun refreshToken(): String?

    /** 网页 Cookie（PHPSESSID 等，供 Web API / FANBOX 使用） */
    fun cookie(): String

    fun saveSession(account: AccountResponse)

    fun savedAccounts(): List<User>

    fun switchAccount(uid: Long): Boolean

    fun snapshot(): SessionSnapshot

    /** 仅提交到发起刷新的同一会话，保留 user 元数据；会话已变化时返回 false。 */
    fun applyTokenRefresh(
        expected: SessionSnapshot,
        accessToken: String,
        refreshToken: String,
        expiresIn: Int,
    ): Boolean

    fun logoutIfCurrent(expected: SessionSnapshot): Boolean

    fun logout()
}

/**
 * 快照代次区分同一账号的重新登录；刷新提交和条件登出与登录共用锁，避免迟到响应污染新会话。
 */
open class SimpleSessionManager(
    private val store: SessionStore,
) : SessionManager {

    private val lock = Any()
    private var generation = 0L

    @Volatile
    private var account: AccountResponse? = null

    override val isLoggedIn: Boolean get() = account?.access_token != null

    override val loggedInUid: Long get() = account?.user?.id ?: 0L

    override val currentUser: AccountResponse? get() = account

    override val isPremium: Boolean get() = account?.user?.is_premium == true

    override fun accessToken(): String =
        account?.access_token ?: throw IllegalStateException("not logged in")

    override fun bearerTokenOrEmpty(): String =
        runCatching { "Bearer " + accessToken() }.getOrDefault("")

    override fun refreshToken(): String? = account?.refresh_token

    override fun cookie(): String = store.getCookie()

    override fun saveSession(account: AccountResponse) {
        synchronized(lock) {
            store.saveAccount(account)
            generation++
            this.account = account
        }
    }

    override fun savedAccounts() = synchronized(lock) {
        store.loadAccounts().mapNotNull { it.user }
    }

    override fun switchAccount(uid: Long): Boolean = synchronized(lock) {
        if (uid <= 0 || uid == loggedInUid) return@synchronized false
        val saved = store.loadAccounts().firstOrNull { it.user?.id == uid && !it.access_token.isNullOrBlank() }
            ?: return@synchronized false
        saveSession(saved)
        true
    }

    override fun snapshot(): SessionSnapshot = synchronized(lock) {
        SessionSnapshot(account, generation)
    }

    override fun applyTokenRefresh(
        expected: SessionSnapshot,
        accessToken: String,
        refreshToken: String,
        expiresIn: Int,
    ): Boolean = synchronized(lock) {
        val current = account ?: return@synchronized false
        if (generation != expected.generation || current !== expected.account) return@synchronized false
        val updated = current.copy(
            access_token = accessToken,
            refresh_token = refreshToken,
            expires_in = expiresIn,
        )
        store.saveAccount(updated)
        account = updated
        true
    }

    override fun logoutIfCurrent(expected: SessionSnapshot): Boolean = synchronized(lock) {
        if (account == null || generation != expected.generation || account !== expected.account) return@synchronized false
        logout()
        true
    }

    override fun logout() {
        synchronized(lock) {
            generation++
            account = null
            store.clear()
        }
    }

    fun restore() {
        synchronized(lock) {
            generation++
            account = store.loadAccount()
        }
    }
}

/** 持久化存储抽象 */
interface SessionStore {
    fun loadAccount(): AccountResponse?
    fun loadAccounts(): List<AccountResponse> = listOfNotNull(loadAccount())
    fun saveAccount(account: AccountResponse)
    fun getCookie(): String
    /** 只移除当前账号及其网页凭据，保留其他账号。 */
    fun clear()
}
