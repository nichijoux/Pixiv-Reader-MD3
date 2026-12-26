package com.pixiv.reader.core.network.session

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.SiteCalls
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job

internal enum class SessionChange { NETWORK, ACCOUNT, INVALIDATED }

/** 令牌刷新与更换连接共用宿主锁。网络交换在锁外，回写时按原连接和登录代次复核。 */
internal class SessionConnections<C : AutoCloseable>(
    private val session: SessionManager,
    private val lock: Any,
    network: PixivNetwork,
    private val create: (ConnectionOwner) -> C,
    private val installed: (C, SessionChange) -> Unit,
) : SiteCalls {
    @Volatile private var owner = connection(SessionVersion(generation()), network)
    private val clients = MutableStateFlow(create(owner))
    val active = clients.asStateFlow()

    override suspend fun <T> request(block: suspend () -> T) = owner.request(block)

    private fun generation() = session.snapshot().generation

    private fun connection(version: SessionVersion, config: PixivNetwork): ConnectionOwner =
        ConnectionOwner(session, lock, version, config, { owner === it }) {
            accountChanged(SessionChange.INVALIDATED)
        }

    fun configure(config: PixivNetwork, persist: () -> Unit = {}) = synchronized(lock) {
        if (owner.revision.generation != generation()) accountChanged(SessionChange.INVALIDATED)
        if (config == owner.network) persist()
        else replace(config, SessionChange.NETWORK, persist)
    }

    fun accountChanged(change: SessionChange = SessionChange.ACCOUNT) = synchronized(lock) {
        if (owner.revision.generation != generation()) replace(owner.network, change) {}
    }

    fun activate(uid: Long): Boolean = synchronized(lock) {
        session.switchAccount(uid).also { if (it) accountChanged() }
    }

    fun logout() = synchronized(lock) {
        session.logout()
        accountChanged()
    }

    private fun isCurrent(expected: C) = expected === active.value && owner.isCurrent()

    fun <T> ifCurrent(expected: C, read: () -> T): T? = synchronized(lock) {
        if (isCurrent(expected)) read() else null
    }

    suspend fun completeLogin(
        expected: C,
        account: AccountResponse?,
        committed: () -> Unit = {},
    ): Boolean {
        val context = currentCoroutineContext()
        return synchronized(lock) {
            context.ensureActive()
            if (!isCurrent(expected)) return@synchronized false
            if (account != null) {
                session.saveSession(account)
                accountChanged()
                committed()
            }
            true
        }
    }

    private fun replace(config: PixivNetwork, change: SessionChange, persist: () -> Unit) {
        val next = connection(owner.revision.reconnect(generation()), config)
        val replacement = create(next)
        try {
            persist()
        } catch (error: Exception) {
            replacement.close()
            throw error
        }
        val previous = clients.value
        owner = next
        clients.value = replacement
        try {
            installed(replacement, change)
        } finally {
            previous.close()
        }
    }
}

internal class ConnectionOwner(
    private val session: SessionManager,
    private val lock: Any,
    val revision: SessionVersion,
    val network: PixivNetwork,
    private val connected: (ConnectionOwner) -> Boolean,
    val invalidated: () -> Unit,
) : SiteCalls, AutoCloseable {
    private val lifetime = RequestLifetime()
    val uid = session.loggedInUid
    fun currentAccount() = session.snapshot().generation == revision.generation
    private fun connected() = lifetime.active && connected(this)
    fun isCurrent() = connected() && currentAccount()

    fun saveIfCurrent(persist: () -> Unit) = synchronized(lock) {
        if (!isCurrent()) throw CancellationException("Account changed")
        persist()
    }

    fun pinned(webCurrent: () -> Boolean = { true }): SessionManager =
        PinnedSession(session, revision, lock, ::connected, webCurrent)

    fun requireCurrent() {
        if (!isCurrent()) throw IOException("Connection changed")
    }

    override suspend fun <T> request(block: suspend () -> T): T {
        requireCurrent()
        return lifetime.request(block).also { requireCurrent() }
    }

    override fun close() = lifetime.close()
}

/** 每次请求有独立子作用域。连接失效时只取消该请求，外层页面、下载和用户取消仍由各自的作用域管理。 */
internal class RequestLifetime : AutoCloseable {
    private val end = Job()
    val active get() = end.isActive

    suspend fun <T> request(block: suspend () -> T): T {
        try {
            return coroutineScope {
                val request = coroutineContext.job
                val handler = end.invokeOnCompletion { request.cancel() }
                try {
                    ensureActive()
                    block().also { ensureActive() }
                } finally {
                    handler.dispose()
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (!active) throw IOException("Connection changed")
            throw e
        }
    }

    override fun close() = end.cancel()
}
