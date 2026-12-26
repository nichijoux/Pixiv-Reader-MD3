package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.shared.allows
import com.pixiv.reader.core.interaction.withRelations
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.ui.component.card.creatorProfile
import com.pixiv.reader.core.ui.component.card.seriesCard
import com.pixiv.reader.core.ui.component.card.SeriesCardLayout
import com.pixiv.reader.core.ui.component.card.pixivCardResources
import com.pixiv.reader.core.ui.component.layout.WorkPane
import com.pixiv.reader.shared.Kind
import androidx.compose.runtime.State
import com.pixiv.reader.core.interaction.BookmarkDraft
import kotlinx.coroutines.CoroutineScope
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
    private val marks: State<Map<String, BookmarkStatus>>,
    private val follows: State<Map<Long, ToggleUiState>>,
    internal val scope: CoroutineScope,
    private val writeFailed: (Throwable) -> Unit = {},
    val onBlocked: () -> Unit,
    val signedIn: () -> Boolean = { true },
    val canFollow: (Long) -> Boolean = { true },
    val allowQueuedToggle: Boolean = false,
    val hero: Boolean = false,
) {
    val menu = CardMenu<T>()

    internal fun mark(key: String) = marks.value[key]
    internal fun followed(id: Long) = follows.value[id]

    @Composable
    fun shown(work: Work): Work {
        val current by remember(this, work) {
            derivedStateOf { work.withRelations(mark(work.blockKey), followed(work.creator.id)) }
        }
        return current
    }

    internal fun toggle(work: Work, enabled: Boolean) =
        quick.relations.launchBookmark(scope, work, enabled, BookmarkDraft(quick.defaultPrivate()), writeFailed, allowQueuedToggle)

    internal fun follow(id: Long, enabled: Boolean) {
        val relations = quick.relations
        if (id <= 0 || !canFollow(id) || relations.followStates.value[id]?.inFlight == true) return
        relations.launchWrite(scope, writeFailed) { relations.follow(id, enabled).getOrThrow() }
    }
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
    val rules = LocalCardBlockRules.current
    val mark by remember(host, work.blockKey) { derivedStateOf { host?.mark(work.blockKey) } }
    val toggle = onToggle ?: host?.takeIf { allowFavorite }?.let { { enabled: Boolean -> it.toggle(work, enabled) } }
    return rememberCardControls(
        work, host?.menu, payload, confirmed = mark?.enabled, onClick = onClick,
        onBlocked = { host?.onBlocked?.invoke() }, onToggle = toggle, onUnknown = onUnknown,
        onEdit = { item, checked -> host?.quick?.open(item, checked) },
        localOnly = localOnly, signedIn = host?.signedIn?.invoke() != false,
        preview = preview && host?.hero == true, localFeedback = host == null,
        enabled = host?.allowQueuedToggle == true || mark?.busy != true,
        rules = { rules }, blocked = blocked,
    )
}

@Composable
private fun <T> CardSession<T>?.CreatorProfileCard(
    profile: CreatorProfile,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    val host = this
    val id = profile.id
    val state by remember(host, id) { derivedStateOf { host?.followed(id) } }
    CreatorProfileLayout(
        profile = profile,
        followed = state?.isOn ?: profile.isFollowed.takeIf { host != null },
        followEnabled = id > 0 && state?.inFlight != true && host?.canFollow?.invoke(id) != false,
        onToggle = { value -> host?.follow(id, value) },
        onClick = onClick, modifier = modifier,
    )
}

/** 列表保持原有分页载荷，在可见行中投影卡片。横滑列表和长按载荷只在实际操作时读取。 */
class WorkCards<T, P>(
    val pages: PageActions,
    internal val session: CardSession<P>?,
    private val display: @Composable (T) -> Work,
    private val payload: (T, Work) -> P,
    val id: (T) -> Long,
    val animated: (T) -> Boolean,
    val count: (Int) -> String,
    val characters: (Int) -> String,
    private val selected: Work? = null,
    private val browse: ((List<T>, Long) -> Unit)? = null,
    private val imageTag: ((String) -> Unit)? = null,
    private val coverUrl: (Work) -> String? = Work::cover,
    private val blocked: (Work, Boolean) -> Boolean? = { _, _ -> null },
    private val animation: ((T) -> (@Composable BoxScope.(Int) -> Unit)?)? = null,
    private val context: @Composable Modifier.(open: () -> Unit) -> Modifier = { this },
    private val bookCount: (Int) -> String = count,
    private val downloadLinks: Boolean = true,
) {
    @Composable
    fun Card(
        row: T,
        modifier: Modifier = Modifier,
        visible: (() -> List<T>)? = null,
        checked: Boolean = false,
        select: (() -> Unit)? = null,
        favorite: ((Work, Boolean) -> Unit)? = null,
        allowFavorite: Boolean = true,
        unknown: ((Work) -> Unit)? = null,
        tag: ((String) -> Unit)? = null,
        series: (Long) -> Unit = pages::openSeries,
        info: SeriesDetailInfo? = null,
        rank: Int? = null,
        height: Dp? = null,
        following: Boolean = false,
        localOnly: Boolean = false,
        cover: (@Composable (Modifier) -> Unit)? = null,
        download: DownloadBadge = DownloadBadge.None,
        badge: (@Composable () -> Unit)? = null,
        open: (Work) -> Unit = pages::openWork,
    ) {
        val source = display(row)
        val work = session?.shown(source) ?: source
        val links = !localOnly || downloadLinks
        val author = { if (links) pages.openAuthor(work.creator, work.kind) }
        when (work.kind) {
            Kind.USER -> {
                val rules = LocalFeedFilter.current
                val profile = remember(work, rules) { work.creatorProfile(rules::allows) }
                session.CreatorProfileCard(profile, { open(work) }, modifier)
                return
            }
            Kind.SERIES -> {
                SeriesCardLayout(
                    work.seriesCard(info), characters, { open(work) }, pixivCardResources,
                    onOpenAuthor = author, modifier = modifier,
                )
                return
            }
            else -> if (!work.isImage && !work.isNovel) return
        }
        val controls = session.controls(
            work, { payload(row, work) }, onClick = select ?: {
                if (work.isImage && visible != null) browse?.invoke(visible(), work.id)
                open(work)
            },
            onToggle = favorite?.let { toggle -> { enabled -> toggle(work, enabled) } },
            onUnknown = unknown?.let { { it(work) } }, allowFavorite = allowFavorite,
            localOnly = localOnly, preview = cover == null, blocked = blocked(work, localOnly),
        )
        val menu = controls.menu
        val gestures = if (select == null && menu != null) modifier.context(menu) else modifier
        val highlighted = if (select != null) checked else selected?.key == work.key
        if (work.isImage) {
            ArtworkCard(
                work, controls, author, tag ?: imageTag, count, height ?: fallbackCoverHeight(work.id),
                compact = LocalIllustDisplayConfig.current.compactCard,
                modifier = gestures.fillMaxWidth(), rank = rank,
                selectionMode = select != null, selected = highlighted, onToggleSelect = select,
                coverUrl = coverUrl(work), download = download, cover = cover, animation = animation?.invoke(row),
            )
        } else {
            NovelCardContent(
                novel = remember(work) { work.novelCard() }, controls = controls, formatCount = bookCount,
                coverWidth = if (following) 88.dp else 104.dp, showFavoriteCount = badge == null,
                coverBadge = badge, onOpenAuthor = author,
                onTagClick = if (links) tag ?: pages::searchNovelTag else ({}),
                onSeriesClick = if (links) series else ({}), modifier = gestures, rank = rank,
                selectionMode = select != null, selected = highlighted, onToggleSelect = select,
            )
        }
    }

    @Composable
    fun PaneCard(
        row: T,
        pane: WorkPane<*>,
        dual: Boolean,
        modifier: Modifier = Modifier,
        visible: (() -> List<T>)? = null,
        favorite: ((Work, Boolean) -> Unit)? = null,
        tag: ((String) -> Unit)? = null,
        following: Boolean = false,
    ) {
        Card(
            row, modifier, visible, favorite = favorite, tag = tag, following = following,
            series = { pane.openSeries(it, dual, pages) },
            open = { pane.openWork(it, dual, pages) },
        )
    }
}
