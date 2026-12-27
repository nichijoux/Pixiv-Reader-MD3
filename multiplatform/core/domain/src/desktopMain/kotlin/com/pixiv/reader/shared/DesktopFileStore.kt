package com.pixiv.reader.shared

import java.nio.file.Path

interface DesktopFileStore : QueueStore {
    suspend fun reserve(download: Download, index: Int, part: Path)
    suspend fun removeSaved(download: Download, cleanup: () -> Unit, active: () -> Boolean)
}
