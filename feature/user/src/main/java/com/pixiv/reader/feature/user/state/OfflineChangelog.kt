package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.network.update.ReleaseArchive
import com.pixiv.reader.core.network.update.ReleaseHistory
import com.pixiv.reader.core.network.update.ReleaseNote
import java.io.IOException

internal class OfflineChangelog(readAsset: (String) -> String) : ReleaseArchive {
    override val entries: List<ReleaseNote>
    override val fallback: String

    init {
        fun read(name: String) = try {
            readAsset(name)
        } catch (_: IOException) {
            ""
        }
        entries = ReleaseHistory.parse(read("history.json"))
        fallback = if (entries.isEmpty()) read("CHANGELOG.md").trim() else ""
    }
}
