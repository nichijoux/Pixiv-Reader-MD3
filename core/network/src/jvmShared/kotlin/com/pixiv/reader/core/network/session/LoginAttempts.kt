package com.pixiv.reader.core.network.session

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
