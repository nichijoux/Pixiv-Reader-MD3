package com.pixiv.reader.desktop

import androidx.compose.ui.graphics.ImageBitmap
import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.WString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/** 壁纸必须有稳定路径。只轮换应用目录内的两张缓存，系统切换失败时仍能读取上一张。 */
internal class DesktopWallpaper(
    private val directory: Path,
    private val format: String,
    private val apply: (Path) -> Unit,
) {
    private val lock = Mutex()
    private var current: Path? = null

    suspend fun set(image: ImageBitmap, valid: suspend () -> Boolean = { true }): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            Files.createDirectories(directory)
            val first = directory.resolve("picture-1.$format")
            val second = directory.resolve("picture-2.$format")
            val active = current ?: listOf(first, second).filter { Files.isRegularFile(it) }
                .maxByOrNull { Files.getLastModifiedTime(it) }
            val next = if (active == first) second else first
            val temp = Files.createTempFile(directory, "preview-", ".$format")
            try {
                val rgb = BufferedImage(image.width, image.height, BufferedImage.TYPE_INT_RGB)
                val row = IntArray(image.width)
                for (y in 0 until image.height) {
                    image.readPixels(row, startY = y, height = 1)
                    rgb.setRGB(0, y, image.width, 1, row, 0, image.width)
                }
                Files.newOutputStream(temp).use { check(ImageIO.write(rgb, format, it)) }
                ensureActive()
                if (!valid()) return@withLock false
                ensureActive()
                Files.move(temp, next, StandardCopyOption.REPLACE_EXISTING)
                try {
                    apply(next)
                    current = next
                    true
                } catch (e: Exception) {
                    Files.deleteIfExists(next)
                    throw e
                }
            } finally {
                Files.deleteIfExists(temp)
            }
        }
    }

    companion object {
        fun detect(root: Path): DesktopWallpaper? {
            val directory = root.resolve("wallpaper")
            val desktop = System.getenv("XDG_CURRENT_DESKTOP").orEmpty().uppercase()
            return when {
                System.getProperty("os.name").startsWith("Windows") -> DesktopWallpaper(directory, "bmp") { path ->
                    val dll = Path.of(requireNotNull(System.getenv("SystemRoot")), "System32", "user32.dll")
                    val set = NativeLibrary.getInstance(dll.toString())
                        .getFunction("SystemParametersInfoW", Function.ALT_CONVENTION)
                    // SPI_SETDESKWALLPAPER，同时写入当前用户配置并通知桌面。
                    check(set.invokeInt(arrayOf(0x14, 0, WString(path.toAbsolutePath().toString()), 3)) != 0)
                }
                "KDE" in desktop && Files.isExecutable(Path.of("/usr/bin/plasma-apply-wallpaperimage")) ->
                    DesktopWallpaper(directory, "png") { path ->
                        runDesktopCommand("/usr/bin/plasma-apply-wallpaperimage", path.toString())
                    }
                "GNOME" in desktop && Files.isExecutable(Path.of("/usr/bin/gsettings")) ->
                    DesktopWallpaper(directory, "png") { path ->
                        val schema = "org.gnome.desktop.background"
                        val uri = path.toUri().toASCIIString()
                        runDesktopCommand("/usr/bin/gsettings", "set", schema, "picture-uri", uri)
                        // 老版本没有深色键，已成功写入的通用背景仍然有效。
                        runCatching { runDesktopCommand("/usr/bin/gsettings", "set", schema, "picture-uri-dark", uri) }
                    }
                else -> null
            }
        }

        private fun runDesktopCommand(vararg args: String) {
            val child = ProcessBuilder(*args).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
            try {
                check(child.waitFor(10, TimeUnit.SECONDS) && child.exitValue() == 0)
            } finally {
                if (child.isAlive) child.destroyForcibly()
            }
        }
    }
}
