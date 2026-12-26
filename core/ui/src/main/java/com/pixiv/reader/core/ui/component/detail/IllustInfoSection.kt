package com.pixiv.reader.core.ui.component.detail

import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction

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
    projected: Work? = null,
) {
    if (illust == null) return
    val work = projected ?: remember(illust) { illust.work().copy(captionHtml = illust.caption) }
    ArtworkInfo(
        work, strings, { formatCount(it.toLong()) }, onOpenUser, onSearchTag, isAuthorFollowed, isAuthorFollowing,
        onToggleFollowAuthor, paneActions, expandableIntro, onOpenIllust, onOpenNovel, onOpenBookmarkUsers,
    )
}
