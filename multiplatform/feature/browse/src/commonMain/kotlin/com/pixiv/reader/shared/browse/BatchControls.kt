package com.pixiv.reader.shared.browse

import androidx.compose.runtime.Composable
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

internal suspend fun AppUi.enqueueSelection(work: Work) {
    downloads.enqueue(work, if (work.isNovel) "pixiv" else "original")
}

@Composable
internal fun downloadHint(novel: Boolean) =
    stringResource(if (novel) Res.string.desktop_offline_read else Res.string.desktop_images)
