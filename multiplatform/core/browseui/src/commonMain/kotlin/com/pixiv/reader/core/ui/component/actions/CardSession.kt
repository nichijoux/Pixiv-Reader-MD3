package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.ui.component.card.ArtworkCard
import com.pixiv.reader.core.ui.component.card.NovelCardContent
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.fallbackCoverHeight
import com.pixiv.reader.shared.novelCard
import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.interaction.BookmarkStatus
import com.pixiv.reader.core.ui.component.card.CardControls
import com.pixiv.reader.core.ui.component.card.CreatorProfile
import com.pixiv.reader.core.ui.component.card.CreatorProfileLayout
import com.pixiv.reader.core.ui.component.card.rememberCardControls
import com.pixiv.reader.shared.Work

/** 一次账号会话只保留一份菜单和快捷编辑器。按键观察覆盖值，避免单次收藏重组整屏卡片。 */
@Stable
class CardSession<T>(
    val quick: QuickBookmarks,
    val rules: () -> CardBlockRules,
    val mark: (String) -> BookmarkStatus?,
    val followed: (Long) -> ToggleUiState?,
    val toggle: (Work, Boolean) -> Unit,
    val follow: (Long, Boolean) -> Unit,
    val onBlocked: () -> Unit,
    val signedIn: () -> Boolean = { true },
    val canFollow: (Long) -> Boolean = { true },
    val allowQueuedToggle: Boolean = false,
    val hero: Boolean = false,
) {
    val menu = CardMenu<T>()
    val blockRules by derivedStateOf(rules)
}

@Composable
fun <T> CardSession<T>?.controls(
    work: Work,
    payload: () -> T,
    onClick: () -> Unit,
    onToggle: ((Boolean) -> Unit)? = null,
    onUnknown: (() -> Unit)? = null,
    allowFavorite: Boolean = true,
    localOnly: Boolean = false,
    preview: Boolean = true,
    blocked: Boolean? = null,
): CardControls {
    val host = this
    val mark by remember(host, work.blockKey) { derivedStateOf { host?.mark?.invoke(work.blockKey) } }
    val toggle = onToggle ?: host?.takeIf { allowFavorite }?.let { { enabled: Boolean -> it.toggle(work, enabled) } }
    return rememberCardControls(
        work, host?.menu, payload, confirmed = mark?.enabled, onClick = onClick,
        onBlocked = { host?.onBlocked?.invoke() }, onToggle = toggle, onUnknown = onUnknown,
        onEdit = { item, checked -> host?.quick?.open(item, checked) },
        localOnly = localOnly, signedIn = host?.signedIn?.invoke() != false,
        preview = preview && host?.hero == true, localFeedback = host == null,
        enabled = host?.allowQueuedToggle == true || mark?.busy != true,
        rules = { host?.blockRules ?: CardBlockRules.Empty }, blocked = blocked,
    )
}

@Composable
fun <T> CardSession<T>?.CreatorCard(
    profile: CreatorProfile,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onToggle: ((Boolean) -> Unit)? = null,
) {
    val host = this
    val id = profile.id
    val state by remember(host, id) { derivedStateOf { host?.followed?.invoke(id) } }
    CreatorProfileLayout(
        profile = profile,
        followed = state?.isOn ?: profile.isFollowed.takeIf { host != null },
        followEnabled = id > 0 && state?.inFlight != true && host?.canFollow?.invoke(id) != false,
        onToggle = { value ->
            if (onToggle != null) onToggle(value) else host?.follow?.invoke(id, value)
        },
        onClick = onClick, modifier = modifier,
    )
}

@Composable
fun <T> CardSession<T>?.EntryCard(
    work: Work,
    payload: () -> T,
    pages: PageActions,
    onClick: () -> Unit,
    formatCount: (Int) -> String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    select: (() -> Unit)? = null,
    favorite: ((Boolean) -> Unit)? = null,
    allowFavorite: Boolean = true,
    unknown: (() -> Unit)? = null,
    onTag: ((String) -> Unit)? = if (work.isNovel) pages::searchNovelTag else pages::searchIllustTag,
    onSeries: (Long) -> Unit = pages::openSeries,
    onAuthor: () -> Unit = { pages.openUser(work.creator.id) },
    rank: Int? = null,
    following: Boolean = false,
    localOnly: Boolean = false,
    blocked: Boolean? = null,
    coverUrl: String? = work.cover,
    cover: (@Composable (Modifier) -> Unit)? = null,
    download: DownloadBadge = DownloadBadge.None,
    badge: (@Composable () -> Unit)? = null,
    context: @Composable Modifier.(open: () -> Unit) -> Modifier = { this },
) {
    val controls = controls(
        work, payload, select ?: onClick, favorite, unknown, allowFavorite, localOnly = localOnly, blocked = blocked,
    )
    val gestures = if (select == null && controls.menu != null) modifier.context(requireNotNull(controls.menu)) else modifier
    if (work.isImage) {
        ArtworkCard(
            work, controls, onAuthor, onTag, formatCount, fallbackCoverHeight(work.id),
            compact = LocalIllustDisplayConfig.current.compactCard,
            modifier = gestures.fillMaxWidth(), rank = rank,
            selectionMode = select != null, selected = selected, onToggleSelect = select,
            coverUrl = coverUrl, download = download, cover = cover,
        )
    } else {
        NovelCardContent(
            novel = remember(work) { work.novelCard() }, controls = controls, formatCount = formatCount,
            coverWidth = if (following) 88.dp else 104.dp, showFavoriteCount = badge == null,
            coverBadge = badge, onOpenAuthor = onAuthor, onTagClick = onTag ?: pages::searchNovelTag,
            onSeriesClick = onSeries, modifier = gestures, rank = rank,
            selectionMode = select != null, selected = selected, onToggleSelect = select,
        )
    }
}
