package com.pixiv.reader.core.ui.component.card

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteActions
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteState

@Composable
fun CreatorProfileCard(
    profile: CreatorProfile,
    onToggleFollow: (Boolean) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val favoriteState = LocalFavoriteState.current
    val favoriteActions = LocalFavoriteActions.current
    val followState by remember(favoriteState, profile.id) {
        derivedStateOf { favoriteState?.followStates?.value?.get(profile.id) }
    }
    CreatorProfileLayout(
        profile = profile,
        followed = followState?.isOn ?: profile.isFollowed.takeIf { favoriteState != null || favoriteActions != null },
        followEnabled = followState?.inFlight != true,
        onToggle = onToggleFollow,
        onClick = onClick,
        modifier = modifier,
    )
}
