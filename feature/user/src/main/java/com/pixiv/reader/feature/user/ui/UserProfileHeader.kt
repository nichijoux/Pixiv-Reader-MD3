package com.pixiv.reader.feature.user.ui

import androidx.compose.runtime.Composable
import com.pixiv.api.model.Profile
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.data.authorInfo
import com.pixiv.reader.feature.user.state.UserSection

@Composable
internal fun UserHeaderProfileRow(
    user: User,
    isSelf: Boolean,
    isFollowed: Boolean,
    isFollowing: Boolean,
    isBlocked: Boolean,
    isBlocking: Boolean,
    onToggleFollow: () -> Unit,
    onFollowPrivately: () -> Unit,
    onToggleBlock: () -> Unit,
    onOpenAvatar: (String) -> Unit,
) {
    UserProfileRow(
        user = user.authorInfo(),
        isSelf = isSelf, isFollowed = isFollowed, isFollowing = isFollowing,
        isBlocked = isBlocked, isBlocking = isBlocking,
        onToggleFollow = onToggleFollow, onFollowPrivately = onFollowPrivately,
        onToggleBlock = onToggleBlock, onOpenAvatar = onOpenAvatar,
    )
}

@Composable
internal fun UserHeaderDetails(
    user: User,
    profile: Profile?,
    onScrollToSection: (UserSection) -> Unit,
    onOpenUserBookmarks: () -> Unit,
    onOpenUserFollowing: () -> Unit,
) {
    UserProfileDetails(
        user = user.authorInfo(profile),
        formatCount = { formatCount(it) },
        onScrollToSection = onScrollToSection,
        onOpenUserBookmarks = onOpenUserBookmarks,
        onOpenUserFollowing = onOpenUserFollowing,
    )
}
