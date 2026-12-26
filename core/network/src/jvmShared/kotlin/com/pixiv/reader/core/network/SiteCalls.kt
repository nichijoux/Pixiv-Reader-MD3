package com.pixiv.reader.core.network

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 站点共享请求解析，连接和凭据的生命周期由客户端控制。 */
interface SiteCalls {
    suspend fun <T> request(block: suspend () -> T): T

    object Direct : SiteCalls {
        override suspend fun <T> request(block: suspend () -> T): T {
            currentCoroutineContext().ensureActive()
            val result = block()
            currentCoroutineContext().ensureActive()
            return result
        }
    }
}
