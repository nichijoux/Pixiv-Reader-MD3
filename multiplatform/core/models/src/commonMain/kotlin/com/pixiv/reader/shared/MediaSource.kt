package com.pixiv.reader.shared

typealias AnimationFrame = com.pixiv.reader.core.common.media.AnimationFrame
data class AnimationInfo(val zip: String, val frames: List<AnimationFrame>)

/** 图片和动画走专用的无 Bearer 通道。按请求限制字节数，取消时关闭底层调用。 */
interface MediaSource {
    suspend fun read(url: String, maxBytes: Int = 32 * 1024 * 1024): ByteArray
    // 回调为数据、块长、文件总长及是否续传。仅 416 确认既有断点已完整时回传零长度续传块。
    suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit)
}
