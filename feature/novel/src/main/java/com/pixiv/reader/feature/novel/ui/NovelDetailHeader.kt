package com.pixiv.reader.feature.novel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.text.CaptionLayout
import com.pixiv.reader.core.ui.component.text.CaptionTranslateBlock
import com.pixiv.reader.feature.novel.R

@Composable
internal fun NovelHeader(
    novel: Novel,
    onOpenUser: (Long) -> Unit,
    expandableIntro: Boolean,
    isAuthorFollowed: Boolean = false,
    isAuthorFollowing: Boolean = false,
    onToggleFollowAuthor: () -> Unit = {},
    onOpenNovel: (Long) -> Unit = {},
    onOpenIllust: (Long) -> Unit = {},
    onSearchTag: (String) -> Unit = {},
) {
    val allTags = remember(novel.id, novel.tags) {
        novel.tags.orEmpty().mapNotNull { tag ->
            (tag.displayName ?: tag.name)?.takeIf { it.isNotBlank() }
        }
    }
    NovelHeaderLayout(
        id = novel.id,
        title = novel.title.orEmpty(),
        publishDate = novel.create_date?.take(10),
        authorId = novel.user?.id,
        authorName = novel.user?.name,
        avatar = novel.user?.profile_image_urls?.best(),
        words = formatCountForNovel(novel.text_length ?: 0),
        favorites = formatCount((novel.total_bookmarks ?: 0).toLong()),
        views = formatCount((novel.total_view ?: 0).toLong()),
        allTags = allTags,
        onOpenUser = onOpenUser,
        isAuthorFollowed = isAuthorFollowed,
        isAuthorFollowing = isAuthorFollowing,
        onToggleFollowAuthor = onToggleFollowAuthor,
        onSearchTag = onSearchTag,
    ) {
        // 手机 6 行截断 + 展开全文，平板完整显示；按钮仅在真的截断时出现
        val caption = novel.caption
        if (!caption.isNullOrBlank()) {
            CaptionLayout(
                caption, expandableIntro, novelIntroStyle(),
                stringResource(R.string.novel_intro_expand), stringResource(R.string.novel_intro_collapse),
                onOpenIllust, onOpenNovel, onOpenUser,
            ) { toggle, actions ->
                CaptionTranslateBlock(caption, actions, toggle)
            }
        }
    }
}
