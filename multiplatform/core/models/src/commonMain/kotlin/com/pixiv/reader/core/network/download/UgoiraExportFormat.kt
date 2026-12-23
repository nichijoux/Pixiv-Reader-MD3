package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.database.entity.ExportFormat

enum class UgoiraExportFormat(val export: ExportFormat) {
    MP4(ExportFormat.MP4),
    GIF(ExportFormat.GIF),
    ZIP(ExportFormat.ZIP);

    val format: String get() = export.value

    companion object {
        fun from(raw: String?): UgoiraExportFormat = entries.firstOrNull { it.format == raw } ?: MP4
    }
}
