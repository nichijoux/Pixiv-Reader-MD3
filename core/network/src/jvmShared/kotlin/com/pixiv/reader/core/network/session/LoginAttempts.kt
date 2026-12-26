package com.pixiv.reader.core.network.session

import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.withContext
import com.pixiv.api.auth.OAuthExchange
import com.pixiv.api.auth.PixivAuthResult
import com.pixiv.api.model.AccountResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.pixiv.api.auth.OAuthCallback

// verifier、issued 也是桌面旧凭据簿中的字段名，禁止在日志中展开对象。
internal class PendingLogin(
    val verifier: String,
    val issued: Long,
    val webOnly: Boolean = false,
)

internal sealed interface LoginReply {
    data object Invalid : LoginReply
    data object Missing : LoginReply
    data object Denied : LoginReply
    data object Web : LoginReply
    class Exchange(val code: String, val verifier: String) : LoginReply
}

internal class LoginAttempts(
    private val lock: Any,
    private val read: () -> PendingLogin?,
    private val write: (PendingLogin?) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun begin(verifier: String, webOnly: Boolean = false) = synchronized(lock) {
        require(verifier.isNotBlank())
        write(PendingLogin(verifier, now(), webOnly))
    }

    fun cancel() = synchronized(lock) { write(null) }

    fun current(): PendingLogin? = synchronized(lock) {
        val pending = read() ?: return null
        val time = now()
        if (pending.issued !in 0L..time || time - pending.issued > 600_000L || pending.verifier.isNullOrBlank()) {
            cancel()
            return null
        }
        pending
    }

    fun take(): PendingLogin? = synchronized(lock) {
        current()?.also { cancel() }
    }

    // 在请求交换前取走验证值。拒绝、交换中取消、重复回调均不会重发。
    fun reply(value: String): LoginReply {
        val response = OAuthCallback.parse(value) ?: return LoginReply.Invalid
        val pending = take() ?: return LoginReply.Missing
        val code = response.code ?: return LoginReply.Denied
        return if (pending.webOnly) LoginReply.Web else LoginReply.Exchange(code, pending.verifier)
    }
}

// 仅串行化授权尝试。网络交换在账号锁之外，切号和退出无需等待浏览器或请求完成。
internal class AccountLogin<C : AutoCloseable, R : Any>(
    private val connections: SessionConnections<C>,
    private val client: (C) -> OAuthExchange<R>,
    private val account: (R) -> AccountResponse?,
    private val discard: () -> Unit,
    private val committed: (browser: Boolean) -> Unit = {},
    private val context: CoroutineContext = EmptyCoroutineContext,
    private val storageError: (Exception) -> Exception = { it },
) {
    private val authorization = Mutex()

    suspend fun <T> withClient(block: suspend (C) -> T): T? {
        // 调度前记住连接，排队期间的切号不能让旧回调消费新账号的凭据。
        val active = connections.active.value
        return withContext(context) {
            authorization.withLock {
                currentCoroutineContext().ensureActive()
                connections.ifCurrent(active) { active }?.let { block(it) }
            }
        }
    }

    suspend fun callback(consume: () -> LoginReply?): R? = withClient { active ->
        val auth = client(active)
        when (val reply = connections.ifCurrent(active, consume)) {
            null -> null
            LoginReply.Invalid, LoginReply.Web -> auth.result(PixivAuthResult.Failure.MissingCode)
            LoginReply.Missing -> auth.result(PixivAuthResult.Failure.MissingVerifier)
            LoginReply.Denied -> auth.result(PixivAuthResult.Failure.Denied)
            is LoginReply.Exchange -> commit(active, auth.exchangeCode(reply.code, reply.verifier), browser = true)
        }
    }

    suspend fun token(value: String): R? = withClient { active ->
        require(value.isNotBlank())
        connections.ifCurrent(active, discard) ?: return@withClient null
        commit(active, client(active).loginWithRefreshToken(value), browser = false)
    }

    private suspend fun commit(active: C, result: R, browser: Boolean): R? = try {
        result.takeIf { connections.completeLogin(active, account(result)) { committed(browser) } }
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        throw storageError(error)
    }
}
