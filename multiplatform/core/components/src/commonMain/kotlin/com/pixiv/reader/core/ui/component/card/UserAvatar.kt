package com.pixiv.reader.core.ui.component.card

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape

@Composable
fun UserAvatar(
    name: String?,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    shape: Shape = androidx.compose.foundation.shape.CircleShape,
    onClick: (() -> Unit)? = null,
    accent: Color = Color.Unspecified,
) {
    AvatarContent(pixivCardResources.image, name, avatarUrl, modifier, shape, onClick, accent)
}
