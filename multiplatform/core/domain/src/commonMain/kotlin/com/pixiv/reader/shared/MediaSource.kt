package com.pixiv.reader.shared

/** 图片和动画走专用的无 Bearer 通道。按请求限制流量，取消时关闭底层调用。 */
interface MediaSource {
    suspend fun read(url: String, maxBytes: Int = 32 * 1024 * 1024): ByteArray
    suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit)
}
