package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.network.update.ReleaseArchive
import com.pixiv.reader.core.network.update.ReleaseHistory
import com.pixiv.reader.core.network.update.ReleaseNote
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

internal class OfflineChangelog(open: (String) -> InputStream?) : ReleaseArchive {
    override val entries: List<ReleaseNote>
    override val fallback: String

    init {
        fun read(name: String) = try {
            open(name)?.use { it.readNotes() }.orEmpty()
        } catch (_: IOException) {
            ""
        }
        entries = ReleaseHistory.parse(read("history.json"))
        fallback = if (entries.isEmpty()) read("CHANGELOG.md").trim() else ""
    }

    // 资源缺失、损坏或超限时回退到包内单版说明，避免读入整份异常归档。
    private fun InputStream.readNotes(): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        while (true) {
            val count = read(buffer, 0, minOf(buffer.size, ReleaseHistory.MAX_BYTES + 1 - output.size()))
            if (count < 0) break
            if (count == 0 || output.size() + count > ReleaseHistory.MAX_BYTES) return ""
            output.write(buffer, 0, count)
        }
        return output.toByteArray().decodeToString(throwOnInvalidSequence = true)
    }
}
