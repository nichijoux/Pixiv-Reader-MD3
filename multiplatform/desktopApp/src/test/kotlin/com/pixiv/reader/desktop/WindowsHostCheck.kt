package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.network.DesktopNetwork
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/** 使用临时用户目录、测试授权请求和打包的启动器，本地运行不写入当前用户的协议关联。 */
object WindowsHostCheck {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        check(System.getProperty("os.name").startsWith("Windows"))
        val binary = Path.of(args.single()).toRealPath()
        check(binary.fileName.toString() == "PixivReader.exe")
        // 只有一次性托管运行器能改变当前用户的协议处理程序。
        if (System.getenv("GITHUB_ACTIONS") == "true" && System.getenv("RUNNER_ENVIRONMENT") == "github-hosted") {
            System.setProperty("jpackage.app-path", binary.toString())
            check(ProtocolRegistration.install())
            check(ProtocolRegistration.install())
            println("User protocol command registered and read back")
        }
        val parent = Files.createTempDirectory("pixiv-host-check-")
        try {
            val root = parent.resolve("PixivReader")
            val first = DesktopNetwork(root) { url -> check(url.startsWith("https://") && url.contains("code_challenge=")) }
            first.authorize()
            check(first.state.value.persistent)
            first.connection.value.close()
            val stored = Files.readAllBytes(root.resolve("auth-profile"))
            check(stored.isNotEmpty() && !stored.decodeToString().contains("pending"))
            val restored = DesktopNetwork(root) {}
            check(restored.state.value.persistent)
            restored.connection.value.close()
            println("DPAPI profile round trip passed")
            val queue = LinkedBlockingQueue<String>()
            val link = "pixiv://account/login?code=integration-fixture&via=browser"
            requireNotNull(DesktopInstance.open(root, "") { queue.add(it) }).use {
                val process = ProcessBuilder(binary.toString(), link).apply {
                    environment()["LOCALAPPDATA"] = parent.toString()
                    environment().remove("JAVA_HOME")
                    environment()["PATH"] = System.getenv("SystemRoot") + "\\System32"
                }.start()
                try {
                    check(process.waitFor(30, TimeUnit.SECONDS) && process.exitValue() == 0)
                    check(queue.poll(5, TimeUnit.SECONDS) == link)
                } finally {
                    if (process.isAlive) process.destroyForcibly().waitFor()
                }
            }
            println("Packaged Windows callback handoff passed")
        } finally {
            Files.walk(parent).use { files -> files.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
    }
}
