package com.pixiv.reader.feature.user.ui

import androidx.annotation.StringRes
import com.pixiv.reader.core.ui.UiStringId

internal data class MeDraftFeedback(
    @param:StringRes val messageRes: UiStringId,
    val kind: MeDraftFeedbackKind,
)
