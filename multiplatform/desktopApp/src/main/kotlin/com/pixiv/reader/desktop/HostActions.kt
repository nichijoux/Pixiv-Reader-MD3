package com.pixiv.reader.desktop

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Font
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.common.format.formatFileSize
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.network.update.ReleaseArchive
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.desktop.network.resolvePixivLink
import com.pixiv.reader.feature.discover.state.durationRange
import com.pixiv.reader.feature.user.state.OfflineChangelog
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.PlatformActions
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.SearchImage
import com.pixiv.reader.shared.design.ReaderFonts
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import java.awt.Desktop
import java.awt.Toolkit
import java.awt.Window
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.text.Collator
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.swing.JFileChooser
import javax.swing.filechooser.FileNameExtensionFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext

internal class HostActions(
    private val library: DesktopLibrary,
    private val window: Window?,
    root: Path? = null,
) : PlatformActions, ReaderFonts {
    private val fontFile = root?.resolve("accounts")?.resolve(library.owner.toString())?.resolve("reader-font.bin")

    override val version: String = javaClass.`package`.implementationVersion ?: System.getProperty("pixiv.desktop.version", "")
    override suspend fun changelog(): ReleaseArchive = withContext(Dispatchers.IO) {
        OfflineChangelog { name ->
            HostActions::class.java.getResourceAsStream("/release/$name")?.bufferedReader()?.use { it.readText() }.orEmpty()
        }
    }

    private val names = Collator.getInstance(Locale.CHINA).apply { strength = Collator.PRIMARY }
    override fun compareUserNames(a: String, b: String) = names.compare(a, b)

    override fun portraitDisplay(): Boolean =
        window?.graphicsConfiguration?.bounds?.let { it.height >= it.width } ?: false

    // 仅查询系统的网络计费状态。缺少系统服务或接口时保留预览图。
    override suspend fun isUnmetered() = withContext(Dispatchers.IO) {
        try {
            if (System.getProperty("os.name").startsWith("Windows")) windowsUnmetered() else linuxUnmetered()
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: java.io.IOException) {
            false
        } catch (_: RuntimeException) {
            false
        }
    }

    private fun windowsUnmetered(): Boolean {
        val path = Path.of(System.getenv("SystemRoot") ?: return false, "System32", "iphlpapi.dll")
        val query = NativeLibrary.getInstance(path.toString())
            .getFunction("GetNetworkConnectivityHint", Function.ALT_CONVENTION)
        // NL_NETWORK_CONNECTIVITY_HINT 包含两个 32 位枚举和三个 BOOLEAN，按 4 字节对齐。
        return Memory(12).use { hint ->
            hint.clear()
            query.invokeInt(arrayOf(hint)) == 0 && hint.getInt(4) == 1 &&
                (8L..10L).all { offset -> hint.getByte(offset) == 0.toByte() }
        }
    }

    private fun linuxUnmetered(): Boolean {
        val child = ProcessBuilder("/usr/bin/busctl", "--system", "get-property", "org.freedesktop.NetworkManager",
            "/org/freedesktop/NetworkManager", "org.freedesktop.NetworkManager", "Metered")
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            if (!child.waitFor(3, TimeUnit.SECONDS) || child.exitValue() != 0) return false
            val cost = child.inputStream.bufferedReader().use { it.readLine()?.trim() }
            return cost == "u 2" || cost == "u 4"
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }

    override fun count(value: Int) = formatCount(value.toLong())
    override fun novelCount(value: Int) = formatCountForNovel(value)
    override fun fileSize(bytes: Long) = formatFileSize(bytes)
    override fun imageSearchLinks(url: String) = ImageReverseSearch.saucenaoUrl(url) to ImageReverseSearch.ascii2dUrl(url)
    override fun parseLink(text: String) = PixivUrlParser.parse(text)
    override suspend fun clipboardLink() = withContext(Dispatchers.IO) {
        runCatching {
            val clipboard = Toolkit.getDefaultToolkit().systemClipboard
            if (!clipboard.isDataFlavorAvailable(DataFlavor.stringFlavor)) return@runCatching null
            val text = clipboard.getData(DataFlavor.stringFlavor) as? String
            text?.takeIf { it.length <= 4096 }?.let(::parseLink)
        }.getOrNull()
    }
    override fun dateRange(bucket: String?) = durationRange(bucket)
    override fun resolveLink(text: String) = resolvePixivLink(text)
    override fun validateNetwork(prefs: Preferences) = DesktopNetwork.validate(prefs)
    override suspend fun probe(prefs: Preferences) = DesktopNetwork.probe(prefs)
    override suspend fun enableProtocol() = withContext(Dispatchers.IO) { ProtocolRegistration.install() }
    override fun openLink(url: String) = browse(url)

    override fun openFile(path: String) {
        val file = Path.of(path).toRealPath()
        require(Files.isRegularFile(file) && file.toFile().extension.lowercase() in
            setOf("jpg", "jpeg", "png", "webp", "gif", "mp4", "txt", "md", "epub", "docx", "pdf", "zip"))
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(file.toFile())
        } else openExternal(file.toString())
    }

    override fun copy(text: String) {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
    }

    override val defaultOutput = Path.of(System.getProperty("user.home"), "Pictures", "PixivReader").toString()

    override suspend fun chooseFolder() = withContext(Dispatchers.Swing) {
        val chooser = JFileChooser().apply { fileSelectionMode = JFileChooser.DIRECTORIES_ONLY }
        if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile.absolutePath else null
    }

    private suspend fun pick(vararg extensions: String) = withContext(Dispatchers.Swing) {
        val chooser = JFileChooser().apply {
            isAcceptAllFileFilterUsed = false
            fileFilter = FileNameExtensionFilter(extensions.joinToString(", "), *extensions)
        }
        if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
    }

    private fun fontData(path: Path): ByteArray {
        val limit = 32 * 1024 * 1024
        check(Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
        val bytes = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS).use { it.readNBytes(limit + 1) }
        require(bytes.isNotEmpty() && bytes.size <= limit)
        return bytes
    }

    private fun createFamily(bytes: ByteArray): FontFamily {
        java.awt.Font.createFont(java.awt.Font.TRUETYPE_FONT, bytes.inputStream())
        return FontFamily(Font("pixiv-font-${library.owner}-${bytes.contentHashCode()}", bytes))
    }

    override suspend fun currentFont(): FontFamily? = withContext(Dispatchers.IO) {
        val file = fontFile ?: return@withContext null
        if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) createFamily(fontData(file)) else null
    }

    override suspend fun importFont(): FontFamily? {
        val input = pick("ttf", "otf") ?: return null
        return importFontFrom(input.toPath())
    }

    internal suspend fun importFontFrom(input: Path): FontFamily {
        val file = checkNotNull(fontFile)
        return withContext(Dispatchers.IO) {
            val bytes = fontData(input)
            val family = createFamily(bytes)
            val temp = Files.createTempFile(file.parent, "reader-font-", ".tmp")
            try {
                Files.write(temp, bytes)
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)
            } finally {
                Files.deleteIfExists(temp)
            }
            family
        }
    }

    override suspend fun clearFont() {
        withContext(Dispatchers.IO) { Files.deleteIfExists(checkNotNull(fontFile)) }
    }

    override suspend fun chooseImage(): SearchImage? {
        val file = pick("jpeg", "jpg", "png", "gif", "bmp") ?: return null
        return withContext(Dispatchers.IO) { prepareSearchImage(file) }
    }

    override suspend fun chooseDocument(): Destination.Reader? {
        val file = pick("txt", "md", "markdown", "epub", "docx", "htm", "html", "pixiv") ?: return null
        val path = file.toPath().toRealPath()
        return Destination.Reader(0L, path.toString(), file.nameWithoutExtension)
    }

    override suspend fun exportLinks(text: String): Boolean {
        val file = withContext(Dispatchers.Swing) {
            val chooser = JFileChooser().apply {
                selectedFile = File("pixiv-links.txt")
                fileFilter = FileNameExtensionFilter("TXT", "txt")
            }
            if (chooser.showSaveDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        } ?: return false
        return writeNewText(file, "txt", text)
    }

    override suspend fun exportBackup(): Boolean {
        val file = withContext(Dispatchers.Swing) {
            val chooser = JFileChooser().apply {
                val stamp = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))
                selectedFile = File("pixiv_reader_backup_$stamp.json")
                fileFilter = FileNameExtensionFilter("JSON", "json")
            }
            if (chooser.showSaveDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFile else null
        } ?: return false
        return writeNewText(file, "json", library.exportJson())
    }

    private suspend fun writeNewText(file: File, suffix: String, content: String): Boolean =
        withContext(Dispatchers.IO) {
            val dest = if (file.extension.equals(suffix, true)) file else File(file.parentFile, "${file.name}.$suffix")
            val part = Files.createTempFile(dest.toPath().parent, ".pixiv-backup-", ".part")
            try {
                Files.writeString(part, content)
                Files.move(part, dest.toPath())
                true
            } finally {
                Files.deleteIfExists(part)
            }
        }

    override suspend fun chooseBackup(): (suspend () -> Unit)? {
        val file = pick("json") ?: return null
        return {
            val json = withContext(Dispatchers.IO) {
                val limit = 32 * 1024 * 1024
                require(file.length() in 1L..limit.toLong())
                val input = file.inputStream().use { it.readNBytes(limit + 1) }
                require(input.size <= limit)
                input.decodeToString()
            }
            library.importJson(json)
        }
    }

    companion object {
        fun browse(url: String) {
            val uri = URI(url)
            require(uri.scheme == "https" && !uri.host.isNullOrBlank() && uri.rawUserInfo == null &&
                (uri.port == -1 || uri.port == 443))
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(uri)
            } else openExternal(uri.toASCIIString())
        }

        private fun openExternal(value: String) {
            val command = when {
                Files.isExecutable(Path.of("/usr/bin/xdg-open")) -> listOf("/usr/bin/xdg-open", value)
                Files.isExecutable(Path.of("/usr/bin/gio")) -> listOf("/usr/bin/gio", "open", value)
                else -> error("Desktop integration unavailable")
            }
            ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        }
    }
}
