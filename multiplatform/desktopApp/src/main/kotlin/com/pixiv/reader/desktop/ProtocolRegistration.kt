package com.pixiv.reader.desktop

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.WinReg
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.LinkOption
import java.nio.file.StandardOpenOption
import java.util.concurrent.TimeUnit

/** 首次注册必须由用户主动启用，登录时只修复本应用已经失效的回调。 */
internal object ProtocolRegistration {
    private const val DESKTOP_ID = "pixiv-reader-callback.desktop"
    private const val MIME = "x-scheme-handler/pixiv"
    private const val KEY = "Software\\Classes\\pixiv"
    private const val COMMAND = "shell\\open\\command"
    private const val LABEL = "URL:Pixiv Reader"
    private const val USER_CHOICE = "Software\\Microsoft\\Windows\\Shell\\Associations\\UrlAssociations\\pixiv\\UserChoice"

    private fun command(vararg args: String): Pair<Boolean, String> {
        val child = ProcessBuilder(*args).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            check(child.waitFor(8, TimeUnit.SECONDS))
            return (child.exitValue() == 0) to child.inputStream.bufferedReader().use { it.readText().trim() }
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }

    private fun launcher(): Path? = System.getProperty("jpackage.app-path")?.let {
        Path.of(it).toRealPath().takeIf(Files::isExecutable)
    }

    fun install(): Boolean {
        val path = launcher() ?: return false
        return if (System.getProperty("os.name").startsWith("Windows")) windows(path, allowCreate = true) else linux(path)
    }

    fun repairWindowsCallback() {
        if (!System.getProperty("os.name").startsWith("Windows")) return
        // 注册表不可写时仍允许浏览器授权和手动粘贴回调。
        runCatching { launcher()?.let { windows(it, allowCreate = false) } }
    }

    internal fun windowsCommand(path: Path): String {
        val executable = path.toString()
        require(executable.none { it.isISOControl() || it == '"' || it == '%' })
        return "\"$executable\" \"%1\""
    }

    internal fun staleWindowsHandler(label: String, command: String): Boolean {
        if (label != LABEL) return false
        return runCatching {
            val path = Path.of(command.substringAfter('"').substringBefore('"'))
            path.isAbsolute && !path.toString().startsWith("\\\\") &&
                path.fileName?.toString().equals("PixivReader.exe", ignoreCase = true) &&
                windowsCommand(path) == command && Files.notExists(path, LinkOption.NOFOLLOW_LINKS)
        }.getOrDefault(false)
    }

    private fun windows(path: Path, allowCreate: Boolean): Boolean {
        val command = windowsCommand(path)
        val merged = WinReg.HKEY_CLASSES_ROOT
        val user = WinReg.HKEY_CURRENT_USER
        val association = "pixiv\\$COMMAND"
        val userCommand = "$KEY\\$COMMAND"
        if (Advapi32Util.registryValueExists(user, USER_CHOICE, "ProgId") &&
            !Advapi32Util.registryGetStringValue(user, USER_CHOICE, "ProgId").equals("pixiv", ignoreCase = true)) return false
        if (Advapi32Util.registryKeyExists(merged, "pixiv")) {
            if (!Advapi32Util.registryValueExists(merged, association, "") ||
                !Advapi32Util.registryValueExists(merged, "pixiv", "URL Protocol") ||
                Advapi32Util.registryValueExists(merged, association, "DelegateExecute")) return false
            val previous = Advapi32Util.registryGetStringValue(merged, association, "")
            if (previous.equals(command, ignoreCase = true)) return true
            // HKCR 会合并机器和用户的注册项。不能用用户项遮盖其他程序的处理器。
            if (!Advapi32Util.registryValueExists(user, KEY, "") ||
                !Advapi32Util.registryValueExists(user, KEY, "URL Protocol") ||
                !Advapi32Util.registryValueExists(user, userCommand, "") ||
                !staleWindowsHandler(Advapi32Util.registryGetStringValue(user, KEY, ""), previous) ||
                Advapi32Util.registryGetStringValue(user, userCommand, "") != previous) return false
        } else {
            if (!allowCreate) return false
            Advapi32Util.registryCreateKey(user, userCommand)
            Advapi32Util.registrySetStringValue(user, KEY, "", LABEL)
            Advapi32Util.registrySetStringValue(user, KEY, "URL Protocol", "")
        }
        // 直接写 REG_SZ 保留带空格或中文目录的引号，不经过命令解释器。
        Advapi32Util.registrySetStringValue(user, userCommand, "", command)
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
