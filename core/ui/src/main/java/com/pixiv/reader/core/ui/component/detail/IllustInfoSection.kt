package com.pixiv.reader.core.ui.component.detail

import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import com.pixiv.reader.core.common.model.detailTagNames
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.text.CaptionLayout

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IllustInfoSection(
    illust: Illust?,
    strings: IllustDetailStrings,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    paneActions: List<DetailBottomAction>,
    expandableIntro: Boolean,
    onOpenIllust: (Long) -> Unit = LocalCaptionLinks.current.openIllust,
    onOpenNovel: (Long) -> Unit = LocalCaptionLinks.current.openNovel,
    onOpenBookmarkUsers: (() -> Unit)? = null,
) {
    if (illust == null) return
    val allTags = remember(illust.id, illust.tags) {
        illust.tags.detailTagNames()
    }
    IllustInfoLayout(
        illustId = illust.id,
        title = illust.title.orEmpty(),
        authorId = illust.user?.id,
        authorName = illust.user?.name,
        avatarUrl = illust.user?.profile_image_urls?.best(),
        views = formatCount((illust.total_view ?: 0).toLong()),
        bookmarks = formatCount((illust.total_bookmarks ?: 0).toLong()),
        pageCount = illust.page_count,
        allTags = allTags,
        strings = strings,
        onOpenUser = onOpenUser,
        onSearchTag = onSearchTag,
        isAuthorFollowed = isAuthorFollowed,
        isAuthorFollowing = isAuthorFollowing,
        onToggleFollowAuthor = onToggleFollowAuthor,
        paneActions = paneActions,
        onOpenBookmarkUsers = onOpenBookmarkUsers?.takeIf { (illust.total_bookmarks ?: 0) > 0 },
    ) {
        val caption = illust.caption
        if (!caption.isNullOrBlank()) {
            CaptionLayout(
                "illust:${illust.id}", caption, expandableIntro, MaterialTheme.typography.bodyMedium,
                strings.expand, strings.collapse,
                onOpenIllust, onOpenNovel, onOpenUser,
            )
        }
    }
}
