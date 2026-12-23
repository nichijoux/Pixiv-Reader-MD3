package com.pixiv.reader.core.database.entity

enum class DownloadStatus(val value: String) {
    PENDING("pending"),
    DOWNLOADING("downloading"),
    DONE("done"),
    FAILED("failed");

    companion object {
        fun from(value: String?): DownloadStatus =
            entries.firstOrNull { it.value == value } ?: PENDING
    }
}

enum class ExportOpenMethod {
    IN_APP,
    SYSTEM,
    NONE,
}

enum class ExportFormat(
    val value: String,
    val openMethod: ExportOpenMethod,
    val mime: String?,
) {
    TXT("TXT", ExportOpenMethod.IN_APP, null),
    EPUB("EPUB", ExportOpenMethod.IN_APP, null),
    PDF("PDF", ExportOpenMethod.SYSTEM, "application/pdf"),
    MARKDOWN("MARKDOWN", ExportOpenMethod.IN_APP, null),
    DOCX("DOCX", ExportOpenMethod.SYSTEM, "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    MP4("MP4", ExportOpenMethod.SYSTEM, "video/mp4"),
    GIF("GIF", ExportOpenMethod.SYSTEM, "image/gif"),
    ZIP("ZIP", ExportOpenMethod.SYSTEM, "application/zip");

    companion object {
        fun from(value: String?): ExportFormat? =
            entries.firstOrNull { it.value == value }
    }
}
