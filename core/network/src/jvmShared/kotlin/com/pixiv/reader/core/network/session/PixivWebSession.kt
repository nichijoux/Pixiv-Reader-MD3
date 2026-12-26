package com.pixiv.reader.core.network.session

import com.pixiv.api.network.AppApi
import com.pixiv.api.network.PixivWebApi
import kotlinx.coroutines.CancellationException
import java.io.IOException

// Android 每次向会话读取 Cookie，桌面更换 Cookie 时直接关闭旧实例。正文缓存只持有代次检查。
class PixivWebSession internal constructor(
    private val owner: ConnectionOwner,
    internal val app: AppApi,
    private val api: PixivWebApi,
    private val credential: () -> String,
    private val version: (String) -> Long? = { 0L },
) : AutoCloseable {
    internal val lifetime = RequestLifetime()
    internal val cookie get() = credential()

    internal fun connected() = owner.isCurrent()

    internal fun guard(value: String = cookie): () -> Boolean {
        val stamp = version(value)
        return { stamp != null && lifetime.active && connected() && stamp == version(cookie) }
    }

    suspend fun <T> request(block: suspend PixivWebApi.(String?) -> T): T = owner.request {
        lifetime.request {
            val saved = cookie
            val valid = guard(saved)
            if (!valid()) throw IOException("Cookie changed")
            api.block(webSessionToken(saved)).also {
                if (!valid()) {
                    if (!lifetime.active) throw IOException("Cookie changed")
                    throw CancellationException("Web session changed")
                }
            }
        }
    }

    override fun close() = lifetime.close()
}

private fun webSessionToken(cookie: String): String? =
    cookie
        .split(';')
        .map { it.trim() }
        .firstOrNull { it.startsWith("csrf_token=") }
        ?.substringAfter('=')
