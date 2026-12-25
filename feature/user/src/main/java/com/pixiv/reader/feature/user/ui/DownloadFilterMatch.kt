package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.feature.user.data.matchesDownloadQuery

internal fun DownloadListFilter.select(entries: List<DownloadEntryEntity>) =
    selectRows(entries, DownloadEntryEntity::status, DownloadEntryEntity::format, DownloadEntryEntity::matchesDownloadQuery)
