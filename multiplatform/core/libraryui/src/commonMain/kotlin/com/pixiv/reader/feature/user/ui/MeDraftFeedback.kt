package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.UiStringId

internal data class MeDraftFeedback(
    val messageRes: UiStringId,
    val kind: MeDraftFeedbackKind,
)
