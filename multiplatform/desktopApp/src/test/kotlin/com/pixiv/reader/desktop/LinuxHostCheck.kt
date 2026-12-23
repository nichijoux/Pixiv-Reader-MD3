package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.network.DesktopNetwork
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** 仅在临时 HOME、隔离 D-Bus、无外网的 Ubuntu 容器中运行，验证实际安装入口。 */
object LinuxHostCheck {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        check(System.getenv("HOME") == "/tmp/pixiv-host-test")
        check(System.getenv("XDG_DATA_HOME") == "/tmp/pixiv-host-test/data")
        check(System.getenv("DBUS_SESSION_BUS_ADDRESS") != null)
        val root = dataDirectory()
        check(!Files.exists(root))
        val first = DesktopNetwork(root) { url -> check(url.startsWith("https://") && url.contains("code_challenge=")) }
        first.authorize()
        check(first.state.value.persistent)
        first.connection.value.close()
        val profile = UUID.fromString(Files.readString(root.resolve("auth-profile")))
        val secret = ProcessBuilder("/usr/bin/secret-tool", "lookup", "application", "pixiv-reader",
            "profile", profile.toString()).start()
        val stored = secret.inputStream.use { it.readBytes() }
        check(secret.waitFor() == 0 && stored.decodeToString().contains("\"pending\""))
        val restored = DesktopNetwork(root) {}
        check(restored.state.value.persistent)
        restored.connection.value.close()
        println("Secret Service round trip passed")
        val binary = Path.of("/opt/pixiv-reader/bin/PixivReader")
        check(Files.isExecutable(binary))
        System.setProperty("jpackage.app-path", binary.toString())
        check(ProtocolRegistration.install())
        check(ProtocolRegistration.install())
        val queue = LinkedBlockingQueue<String>()
        val link = "pixiv://account/login?code=integration-fixture"
        requireNotNull(DesktopInstance.open(root, "") { queue.add(it) }).use {
            val open = ProcessBuilder("/usr/bin/gio", "open", link).inheritIO().start()
            check(open.waitFor(10, TimeUnit.SECONDS) && open.exitValue() == 0)
            check(link == queue.poll(12, TimeUnit.SECONDS))
        }
        println("Installed GIO protocol handoff passed")
    }
}
