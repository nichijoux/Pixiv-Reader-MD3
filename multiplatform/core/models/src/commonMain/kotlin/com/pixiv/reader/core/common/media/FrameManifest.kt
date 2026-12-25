package com.pixiv.reader.core.common.media

const val ANIMATION_ARCHIVE_BYTES = 96 * 1024 * 1024
const val ANIMATION_FRAME_BYTES = 24 * 1024 * 1024
const val ANIMATION_TOTAL_BYTES = 192 * 1024 * 1024
const val ANIMATION_FRAME_LIMIT = 5000
const val ANIMATION_FRAME_PIXELS = 20_000_000L

fun frameDuration(delay: Int?) = (delay ?: 80).coerceIn(10, 60_000)

data class AnimationFrame(val file: String, val durationMillis: Int)

private val imageTypes = setOf("jpg", "jpeg", "png", "webp", "gif")

class FrameManifest(input: List<AnimationFrame>) {
    val files: Set<String>
    val frames: List<AnimationFrame>

    init {
        require(input.size in 1..ANIMATION_FRAME_LIMIT)
        val names = mutableMapOf<String, String>()
        frames = input.map { frame ->
            val file = frame.file
            require(file.isNotBlank() && file.length <= 1024 && file.none { it.isISOControl() || it in "\\:" })
            val path = file.split('/')
            require(path.none { it.isBlank() || it == "." || it == ".." })
            val leaf = path.last().lowercase()
            require(leaf.substringAfterLast('.', "") in imageTypes)
            // Android 使用末段文件名。允许重复播放同一帧，但两个条目不能指向同一落盘文件。
            require(names.getOrPut(leaf) { file } == file)
            val delay = frameDuration(frame.durationMillis)
            if (delay == frame.durationMillis) frame else frame.copy(durationMillis = delay)
        }
        files = names.values.toSet()
    }
}
