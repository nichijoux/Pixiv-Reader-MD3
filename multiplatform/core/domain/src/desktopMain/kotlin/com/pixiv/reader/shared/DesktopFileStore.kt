package com.pixiv.reader.shared

import java.nio.file.Path

class UnverifiedFiles(val fingerprints: Map<Path, String>) : IllegalStateException()

interface DesktopFileStore : QueueStore {
    suspend fun reserve(download: Download, index: Int, part: Path)
    suspend fun removeSaved(
        download: Download, cleanup: () -> Unit,
        legacyTarget: (Int, Path) -> Boolean = { _, _ -> false },
        confirmed: Map<Path, String> = emptyMap(),
        active: () -> Boolean,
    )
}
