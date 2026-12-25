package com.pixiv.reader.desktop

import com.pixiv.reader.shared.FirstRunConsent
import com.pixiv.reader.core.common.config.CURRENT_DISCLAIMER_VERSION
import com.pixiv.reader.core.common.config.disclaimerConfirmed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption

/** 与 Android 首次启动相同，按声明版本、按安装环境记录，不随账号或备份迁移。 */
internal class DesktopConsent(private val directory: Path) : FirstRunConsent {
    private val marker = directory.resolve("disclaimer-version")
    private val confirmed = MutableStateFlow(runCatching {
        Files.isRegularFile(marker, LinkOption.NOFOLLOW_LINKS) && Files.size(marker) == 1L &&
            Files.newInputStream(marker, LinkOption.NOFOLLOW_LINKS).use {
                // 单字节设备标记只识别本版本已发布的值，损坏或未知值须重新确认。
                val value = it.read()
                value in 1..CURRENT_DISCLAIMER_VERSION && disclaimerConfirmed(value)
            }
    }.getOrDefault(false))
    override val accepted = confirmed.asStateFlow()

    override suspend fun accept(): Unit = withContext(Dispatchers.IO) {
        val temporary = Files.createTempFile(directory, ".disclaimer-", ".part")
        try {
            Files.write(temporary, byteArrayOf(CURRENT_DISCLAIMER_VERSION.toByte()))
            Files.move(temporary, marker, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            confirmed.value = true
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
