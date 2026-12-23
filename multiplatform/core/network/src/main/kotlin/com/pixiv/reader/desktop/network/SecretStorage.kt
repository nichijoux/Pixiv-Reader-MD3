package com.pixiv.reader.desktop.network

import com.sun.jna.platform.win32.Crypt32Util
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

internal interface SecretStorage {
    fun read(): ByteArray?
    fun write(value: ByteArray)
}

internal fun secretStorage(directory: Path): SecretStorage? {
    Files.createDirectories(directory)
    val index = directory.resolve("auth-profile")
    return when {
        System.getProperty("os.name").startsWith("Windows") -> WindowsSecrets(index)
        Files.isExecutable(Path.of("/usr/bin/secret-tool")) -> LinuxSecrets(index)
        else -> null
    }
}

private fun replaceFile(path: Path, bytes: ByteArray) {
    val staging = Files.createTempFile(path.parent, ".auth-", ".part")
    try {
        Files.write(staging, bytes)
        Files.move(staging, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    } finally {
        Files.deleteIfExists(staging)
    }
}

private class WindowsSecrets(private val path: Path) : SecretStorage {
    override fun read() = if (Files.exists(path)) Crypt32Util.cryptUnprotectData(Files.readAllBytes(path)) else null
    override fun write(value: ByteArray) = replaceFile(path, Crypt32Util.cryptProtectData(value))
}

/** Linux 配置目录只保存随机索引。凭据经标准输入交给当前桌面的 Secret Service。 */
private class LinuxSecrets(private val index: Path) : SecretStorage {
    private val profile by lazy {
        if (Files.exists(index)) UUID.fromString(Files.readString(index)) else UUID.randomUUID()
    }

    override fun read(): ByteArray? = if (Files.exists(index)) invoke(null) else null

    override fun write(value: ByteArray) {
        invoke(value)
        if (!Files.exists(index)) replaceFile(index, profile.toString().toByteArray())
    }

    private fun invoke(input: ByteArray?): ByteArray {
        val command = if (input == null) listOf("lookup") else listOf("store", "--label=Pixiv Reader")
        val child = ProcessBuilder(listOf("/usr/bin/secret-tool") + command +
            listOf("application", "pixiv-reader", "profile", profile.toString()))
            .redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            val output = CompletableFuture.supplyAsync {
                child.inputStream.use { it.readNBytes(2 * 1024 * 1024) }
            }
            val writer = CompletableFuture.runAsync {
                child.outputStream.use { if (input != null) it.write(input) }
            }
            check(child.waitFor(20, TimeUnit.SECONDS) && child.exitValue() == 0)
            writer.get(2, TimeUnit.SECONDS)
            return output.get(2, TimeUnit.SECONDS)
        } finally {
            if (child.isAlive) child.destroyForcibly()
        }
    }
}
