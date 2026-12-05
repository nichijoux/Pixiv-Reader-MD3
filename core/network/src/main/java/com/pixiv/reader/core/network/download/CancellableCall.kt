package com.pixiv.reader.core.network.download

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Response

/** 响应仅在 block 内有效；取消绑定覆盖等待响应头和读取正文，不能返回响应供块外读取。 */
suspend fun <T> Call.executeCancellable(block: suspend (Response) -> T): T = coroutineScope {
    val call = this@executeCancellable
    // 独立等待取消，且不依赖被 execute/read 阻塞的线程恢复后才关闭连接。
    val cancellation = launch(Dispatchers.Unconfined, start = CoroutineStart.UNDISPATCHED) {
        try {
            awaitCancellation()
        } finally {
            call.cancel()
        }
    }
    try {
        ensureActive()
        call.execute().use { block(it) }
    } catch (error: Exception) {
        ensureActive()
        throw error
    } finally {
        cancellation.cancel()
    }
}
