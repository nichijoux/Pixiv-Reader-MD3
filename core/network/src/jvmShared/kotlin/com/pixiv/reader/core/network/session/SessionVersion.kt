package com.pixiv.reader.core.network.session

import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SessionSnapshot
import java.io.IOException

// 代次由 SimpleSessionManager 唯一分配。刷新令牌不换代，换代理只替换连接。
internal data class SessionVersion(val generation: Long, val connection: Long = 0L) {
    fun reconnect(generation: Long) = SessionVersion(generation, connection + 1)
}

internal class PinnedSession(
    private val delegate: SessionManager,
    private val owner: SessionVersion,
    private val lock: Any,
    private val connected: () -> Boolean,
    private val webCurrent: () -> Boolean = { true },
) : SessionManager by delegate {
    override fun snapshot() = delegate.snapshot().also {
        if (it.generation != owner.generation || !connected()) throw IOException("Session changed")
    }

    override fun cookie(): String = synchronized(lock) {
        val value = delegate.cookie()
        snapshot()
        if (!webCurrent()) throw IOException("Cookie changed")
        value
    }

    // 刷新和条件登出在拦截器线程提交，检查版本与写入之间不允许换连接。
    override fun applyTokenRefresh(
        expected: SessionSnapshot, accessToken: String, refreshToken: String, expiresIn: Int,
    ) = synchronized(lock) {
        connected() && expected.generation == owner.generation &&
            delegate.applyTokenRefresh(expected, accessToken, refreshToken, expiresIn)
    }

    override fun logoutIfCurrent(expected: SessionSnapshot) = synchronized(lock) {
        connected() && expected.generation == owner.generation && delegate.logoutIfCurrent(expected)
    }
}
