package com.pixiv.reader.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit

/** 只在用户主动启用浏览器回调、且有实际安装入口时注册。 */
internal object ProtocolRegistration {
    private const val DESKTOP_ID = "pixiv-reader-callback.desktop"
    private const val MIME = "x-scheme-handler/pixiv"
    private const val KEY = "Software\\Classes\\pixiv"
    private const val COMMAND = "shell\\open\\command"

    private fun command(vararg args: String): Pair<Boolean, String> {
        val child = ProcessBuilder(*args).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            check(child.waitFor(8, TimeUnit.SECONDS))
            return (child.exitValue() == 0) to child.inputStream.bufferedReader().use { it.readText().trim() }
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }

    fun install(): Boolean {
        val path = System.getProperty("jpackage.app-path")?.let { Path.of(it).toRealPath() } ?: return false
        if (!Files.isExecutable(path)) return false
        return if (System.getProperty("os.name").startsWith("Windows")) windows(path) else linux(path)
    }

    internal fun windowsCommand(path: Path): String {
        val executable = path.toString()
        require(executable.none { it.isISOControl() || it == '"' || it == '%' })
        return "\"$executable\" \"%1\""
    }

    private fun windows(path: Path): Boolean {
        val command = windowsCommand(path)
        val merged = WinReg.HKEY_CLASSES_ROOT
        val user = WinReg.HKEY_CURRENT_USER
        val association = "pixiv\\$COMMAND"
        if (Advapi32Util.registryKeyExists(merged, "pixiv")) {
            if (!Advapi32Util.registryValueExists(merged, association, "")) return false
            val previous = Advapi32Util.registryGetStringValue(merged, association, "")
            return previous.equals(command, ignoreCase = true) &&
                Advapi32Util.registryValueExists(merged, "pixiv", "URL Protocol")
        }
        // 直接写 REG_SZ 保留带空格或中文目录的引号，不经过命令解释器。
        Advapi32Util.registryCreateKey(user, "$KEY\\$COMMAND")
        Advapi32Util.registrySetStringValue(user, KEY, "", "URL:Pixiv Reader")
        Advapi32Util.registrySetStringValue(user, KEY, "URL Protocol", "")
        Advapi32Util.registrySetStringValue(user, "$KEY\\$COMMAND", "", command)
        return Advapi32Util.registryGetStringValue(merged, association, "") == command
    }

    private fun linux(path: Path): Boolean {
        val tool = "/usr/bin/xdg-mime"
        if (!Files.isExecutable(Path.of(tool))) return false
        val old = command(tool, "query", "default", MIME)
        if (!old.first || old.second.isNotEmpty() && old.second != DESKTOP_ID) return false
        val xdg = System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() }
        val data = xdg?.let { Path.of(it) }?.takeIf { it.isAbsolute } ?: Path.of(System.getProperty("user.home"), ".local", "share")
        val folder = Files.createDirectories(data.resolve("applications"))
        val handler = folder.resolve(DESKTOP_ID)
        if (!prepareHandler(handler, desktopEntry(path))) return false
        return command(tool, "default", DESKTOP_ID, MIME).first
    }

    // 同名应用也可能来自其他安装目录。仅复用完全相同的现有处理器。
    internal fun prepareHandler(handler: Path, entry: String): Boolean {
        if (Files.exists(handler, LinkOption.NOFOLLOW_LINKS)) {
            return Files.isRegularFile(handler, LinkOption.NOFOLLOW_LINKS) &&
                Files.size(handler) == entry.toByteArray().size.toLong() && Files.readString(handler) == entry
        }
        Files.writeString(handler, entry, StandardOpenOption.CREATE_NEW)
        return true
    }

    internal fun desktopEntry(path: Path): String {
        val executable = path.toString()
        require(executable.none { it.isISOControl() || it in setOf('"', '`', '$', '\\', '%') })
        return """
            [Desktop Entry]
            Type=Application
            Name=Pixiv Reader
            Exec="$executable" %u
            NoDisplay=true
            Terminal=false
            MimeType=$MIME;
        """.trimIndent() + "\n"
    }
}
