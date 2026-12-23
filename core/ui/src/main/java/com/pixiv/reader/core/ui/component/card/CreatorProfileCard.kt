package com.pixiv.reader.core.ui.component.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteActions
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteState

@Composable
fun CreatorProfileCard(
    profile: CreatorProfile,
    onToggleFollow: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 基于根宿主单次采集快照按用户 ID 精准派生，零协程订阅且仅命中卡片重组
    val favoriteState = LocalFavoriteState.current
    val favoriteActions = LocalFavoriteActions.current
    val followedOverride by remember(favoriteState, profile.id) {
        derivedStateOf { favoriteState?.followedUsers?.value?.get(profile.id) }
    }
    var localFollowed by remember(profile.id, profile.isFollowed) { mutableStateOf(profile.isFollowed) }
    val followed = followedOverride ?: localFollowed

    CreatorProfileLayout(
        profile = profile,
        followed = followed,
        onToggle = {
            val next = !followed
            if (favoriteState == null && favoriteActions == null) localFollowed = next
            onToggleFollow(next)
        },
        onClick = onClick,
        modifier = modifier,
    ) { url, description, imageModifier ->
        AsyncImage(model = url, contentDescription = description, contentScale = ContentScale.Crop, modifier = imageModifier)
    }
}
