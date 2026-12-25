package com.pixiv.reader.desktop

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_PIXELS
import com.pixiv.reader.core.common.media.ImageCache
import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.common.media.imageCache
import com.pixiv.reader.desktop.data.DesktopPreviews
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.shared.DownloadPage
import com.pixiv.reader.shared.Downloads
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import com.pixiv.reader.shared.design.ArtworkLoader
import com.pixiv.reader.shared.design.Frames
import com.pixiv.reader.shared.AnimationInfo
import com.pixiv.reader.desktop.download.AnimationArchive
import kotlinx.coroutines.Dispatchers
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.Surface
import org.jetbrains.skia.svg.SVGDOM

/** 解码缓存和下载并发按会话隔离，滚出视野后取消底层请求。 */
internal class DesktopArtwork(
    private val media: MediaSource,
    private val downloads: Downloads? = null,
    private val wallpaper: DesktopWallpaper? = null,
    private val previews: DesktopPreviews? = null,
    private val connection: () -> Any? = { Unit },
) : ArtworkLoader {
    override val canSetWallpaper get() = wallpaper != null

    override suspend fun setWallpaper(url: String, valid: suspend () -> Boolean): Boolean {
        val target = wallpaper ?: return false
        val owner = connection() ?: return false
        val image = load(url)
        return target.set(image) { valid() && connection() === owner }
    }

    private val requests = previews?.requests ?: ImageRequests()
    private val cache = LinkedHashMap<String, ImageBitmap>(128, 0.75f, true)
    private var cacheGeneration = 0L
    private val locks = Array(128) { Mutex() }
    private val permits = Semaphore(10)
    private val maxBytes = (Runtime.getRuntime().maxMemory() / 6).coerceIn(32L shl 20, 192L shl 20)
    private var used = 0L

    override suspend fun animation(info: AnimationInfo): Frames = requests.load(connection) { check ->
        val bytes = media.read(info.zip, ANIMATION_ARCHIVE_BYTES)
        check()
        val archive = withContext(Dispatchers.Default) { AnimationArchive.decode(bytes, info) }
        DecodedFrames(archive)
    }

    private class DecodedFrames(archive: AnimationArchive) : Frames {
        private val source = AtomicReference<AnimationArchive?>(archive)
        override val count = archive.count
        override fun duration(index: Int) = checkNotNull(source.get()).duration(index)

        override suspend fun frame(index: Int): ImageBitmap = withContext(Dispatchers.Default) {
            val frame = checkNotNull(source.get())
            decodeBitmap(frame.bytes(index), ANIMATION_FRAME_PIXELS).also { check(frame === source.get()) }
        }

        override fun close() = source.set(null)
    }

    override suspend fun fromBytes(bytes: ByteArray): ImageBitmap = withContext(Dispatchers.Default) {
        decodeBitmap(bytes, ANIMATION_FRAME_PIXELS)
    }

    override suspend fun load(url: String): ImageBitmap {
        val key = "remote:$url"
        return requests.load(connection, cached = { memoryImage(key) }) { check ->
            withContext(Dispatchers.IO) {
                check()
                val policy = imageCache(url)
                if (policy == ImageCache.NONE) {
                    permits.withPermit {
                        check()
                        bitmap(media.read(url, IMAGE_LIMIT)).also { check() }
                    }
                } else {
                    val preview = url.takeIf { policy == ImageCache.PREVIEW }
                    decode(key, preview, check) { media.read(url, IMAGE_LIMIT) }
                }
            }
        }
    }

    // 只允许当前会话已完成的原图任务按页读取。网络 URL 和导入的历史记录不能作为本地路径。
    override suspend fun load(page: DownloadPage): ImageBitmap = withContext(Dispatchers.IO) {
        val entries = requireNotNull(downloads).entries
        val snapshot = entries.value
        val item = snapshot.first { it.key == page.key }
        require(item.state == "done" && item.key.format == "original" && item.work.isImage)
        require(item.key.type == "illust" && item.work.id == item.key.id && (page.owner == null || item.owner == page.owner))
        val source = requireNotNull(item.files.getOrNull(page.index)?.takeIf(String::isNotBlank))
        fun checkPage() {
            val current = entries.value
            check(connection() != null && (current === snapshot || current.any {
                it.key == page.key && it.owner == item.owner && it.state == "done" && it.files.getOrNull(page.index) == source
            }))
        }
        checkPage()
        val file = Path.of(source)
        require(file.isAbsolute)
        val attrs = Files.readAttributes(file, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        require(attrs.isRegularFile && attrs.size() in 1..IMAGE_LIMIT.toLong())
        decode("file:${item.owner}:${attrs.lastModifiedTime()}:${attrs.size()}:$file", check = ::checkPage) {
            Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS).use {
                it.readNBytes(IMAGE_LIMIT + 1).also { bytes -> require(bytes.size <= IMAGE_LIMIT) }
            }
        }.also { checkPage() }
    }

    private suspend fun bitmap(bytes: ByteArray): ImageBitmap = withContext(Dispatchers.Default) {
        decodeBitmap(bytes, 80_000_000L)
    }

    private fun memoryImage(key: String) = synchronized(cache) {
        val generation = previews?.generation ?: 0L
        if (generation != cacheGeneration) {
            cache.clear()
            used = 0
            cacheGeneration = generation
        }
        cache[key]
    }

    private suspend fun decode(
        key: String,
        remote: String? = null,
        check: () -> Unit = {},
        read: suspend () -> ByteArray,
    ): ImageBitmap =
        locks[key.hashCode().and(127)].withLock {
            check()
            memoryImage(key) ?: permits.withPermit {
                val generation = previews?.generation ?: 0L
                check()
                val saved = remote?.let { previews?.read(it) }
                val cached = saved?.let {
                    try {
                        bitmap(it)
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                }
                val result = cached ?: run {
                    check()
                    val bytes = read()
                    check()
                    val decoded = bitmap(bytes)
                    check()
                    if (remote != null) previews?.write(remote, bytes, generation)
                    decoded
                }
                synchronized(cache) {
                    check()
                    val size = result.width.toLong() * result.height * 4
                    if (size <= maxBytes && generation == cacheGeneration) {
                        while (used + size > maxBytes && cache.isNotEmpty()) {
                            val removed = cache.remove(cache.keys.first()) ?: break
                            used -= removed.width.toLong() * removed.height * 4
                        }
                        cache[key] = result
                        used += size
                    }
                }
                result
            }
        }
}

private fun decodeBitmap(bytes: ByteArray, maxPixels: Long): ImageBitmap =
    Image.makeFromEncoded(bytes).use { image ->
        require(image.width.toLong() * image.height <= maxPixels)
        image.toComposeImageBitmap()
    }

private const val IMAGE_LIMIT = 64 * 1024 * 1024

internal val desktopIconSizes = listOf(16, 20, 24, 32, 40, 48, 64, 96, 128, 256)

internal fun renderIcon(pixels: Int): Image {
    // 小尺寸原稿加宽了书页，避免标题栏缩放后书脊与字母粘连。
    val resource = if (pixels <= 24) "/pixiv-reader-small.svg" else "/pixiv-reader.svg"
    val bytes = requireNotNull(DesktopArtwork::class.java.getResourceAsStream(resource)).use { it.readBytes() }
    return Surface.makeRasterN32Premul(pixels, pixels).use { surface ->
        Data.makeFromBytes(bytes).use { data ->
            SVGDOM(data).use { svg ->
                svg.setContainerSize(pixels.toFloat(), pixels.toFloat())
                svg.render(surface.canvas)
            }
        }
        surface.makeImageSnapshot()
    }
}
