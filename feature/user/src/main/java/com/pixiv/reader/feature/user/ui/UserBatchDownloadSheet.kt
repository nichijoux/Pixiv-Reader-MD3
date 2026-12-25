package com.pixiv.reader.feature.user.ui

import androidx.compose.runtime.Composable
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter

@Composable
internal fun UserBatchDownloadSheet(
    user: AuthorInfo,
    activeBatch: BatchDownloadEntity?,
    onStart: (BatchDownloadSpec) -> Unit,
    onOpenDownloads: () -> Unit,
    onDismiss: () -> Unit,
) {
    UserBatchDownloadLayout(
        user = user,
        activeBatch = activeBatch != null,
        defaultExcludeR18 = LocalContentFilter.current.hideR18,
        defaultLimit = BatchDownloadSpec.DEFAULT_MAX_PER_CATEGORY,
        onStart = { draft ->
            onStart(BatchDownloadSpec(
                targetUserId = user.id,
                targetUserName = user.name.orEmpty().ifBlank { user.id.toString() },
                targetUserAvatarUrl = user.avatar,
                includeIllust = draft.includeIllust,
                includeManga = draft.includeManga,
                includeNovel = draft.includeNovel,
                novelFormat = draft.novelFormat,
                maxPerCategory = draft.maxPerCategory,
                skipExisting = draft.skipExisting,
                excludeR18 = draft.excludeR18,
                unmeteredOnly = draft.unmeteredOnly,
            ))
        },
        onOpenDownloads = onOpenDownloads,
        onDismiss = onDismiss,
    )
}
