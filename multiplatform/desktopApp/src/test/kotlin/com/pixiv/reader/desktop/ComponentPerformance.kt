package com.pixiv.reader.desktop

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.app.TabletSceneData
import com.pixiv.reader.core.comment.ui.CommentFields
import com.pixiv.reader.core.comment.ui.CommentListContent
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.actions.CardMaskState
import com.pixiv.reader.core.ui.component.card.NovelCardLayout
import com.pixiv.reader.core.ui.component.card.pixivCardResources
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.input.PageSelection
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.KeepAliveTabContainer
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.SelectableResults
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.desktop.DesktopPerformance.frame
import com.pixiv.reader.desktop.DesktopPerformance.times
import com.pixiv.reader.desktop.DesktopPerformance.visible
import com.pixiv.reader.shared.Comment
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Sticker
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.me_thumb_quality_large
import com.pixiv.reader.shared.resources.me_thumb_quality_medium
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

internal val componentCases = setOf("skeleton", "hidden", "removed", "selection", "cards", "comments", "reply", "draft", "pill")

private object SampleFields : CommentFields<Comment, Sticker> {
    override val Comment.commentId get() = id
    override val Comment.postedAt get() = date
    override val Comment.bodyText get() = text
    override val Comment.authorId get() = author.id
    override val Comment.authorName get() = author.name
    override val Comment.authorIcon get() = author.avatar
    override val Comment.hasReplies get() = replies
    override val Comment.parentName get() = replyTo
    override val Comment.stampUrl get() = stamp
    override val Sticker.pickerId get() = id
    override val Sticker.pickerUrl get() = url
}

@OptIn(ExperimentalComposeUiApi::class)
internal suspend fun componentSample(case: String, trace: ComposeTrace?): Map<String, Number> {
    val rows = (1L..24L).map { Comment(it, Creator(it, "Author"), "Test $it", "2025-01-01", case == "reply" && it == 1L, null) }
    val replies = if (case == "reply") mapOf(1L to listOf(rows.last().copy(id = 25, text = "Reply"))) else emptyMap()
    var draft by mutableStateOf("")
    var translations by mutableStateOf(emptyMap<Long, String>())
    var tab by mutableStateOf("loading")
    val selection = PageSelection<Long>()
    val selecting = case == "selection" || case == "cards"
    val page = PagedUiState((1L..40L).toList(), false, false, false, null)
    val labels = listOf(0 to Res.string.me_thumb_quality_medium, 1 to Res.string.me_thumb_quality_large)
    lateinit var pager: PagerState
    var commits = 0
    var firstChecked = false
    val stats = mutableMapOf<String, Number>()
    trace?.start()
    val scene = ImageComposeScene(TabletSceneData.WIDTH, TabletSceneData.HEIGHT, Density(1f), coroutineContext = Dispatchers.Swing) {
        PixivReaderTheme(darkTheme = false) {
            when (case) {
                "skeleton" -> IllustWaterfallSkeleton()
                "hidden", "removed" -> KeepAliveTabContainer(
                    visitedTabs = if (case == "removed" && tab == "empty") listOf("empty") else listOf("loading", "empty"),
                    activeTab = tab,
                    tabOrder = mapOf("loading" to 0, "empty" to 1),
                    tabHost = { _, _, content -> content() },
                ) { if (it == "loading") IllustWaterfallSkeleton() else Text("Empty") }
                "selection", "cards" -> SelectableResults(
                    page, images = false, books = true, bookmark = true, idOf = { it }, selection = selection,
                    itemFilter = null, grid = null, list = null, pinch = false, onLoadMore = {},
                ) { id, _, modifier, checked, toggle ->
                    if (trace != null) SideEffect {
                        commits++
                        if (id == 1L) firstChecked = checked
                    }
                    if (case == "selection") Text("$id $checked", Modifier.height(60.dp))
                    else NovelCardLayout(
                        novel = remember(id) {
                            NovelCardData(id, "Novel $id", null, 7L, "Bob", null, "2026-03-15", "Voyages",
                                seriesId = 43L, favoriteCount = 235, wordCount = 1234, tags = listOf("sky", "sea", "tree"))
                        },
                        block = remember { CardBlockGesture(CardMaskState.NONE, {}, null) },
                        bookmark = null, favoriteCount = "235", wordCount = "1.2K",
                        onOpenAuthor = {}, onTagClick = {}, onSeriesClick = {}, resources = pixivCardResources,
                        modifier = modifier, selectionMode = true, selected = checked, onToggleSelect = toggle,
                    ) {}
                }
                "pill" -> {
                    pager = rememberPagerState { 2 }
                    PillSegmentedRow(labels, pager.currentPage, {}, pagerState = pager)
                }
                else -> SampleFields.CommentListContent(
                    rows, rows.size, isLoading = false, isLoadingMore = false, hasMore = false, error = null,
                    replies = replies, repliesLoading = emptySet(), repliesFailed = emptySet(), expandedReplies = emptySet(),
                    draft = draft, replyTarget = null, stamps = emptyList(), emptyText = "",
                    onLoadComments = {}, onLoadMoreComments = {}, onOpenUser = {}, onReply = { _, _ -> },
                    onLoadReplies = {}, onRetryReplies = {}, onToggleRepliesExpanded = {}, onDraftChange = {},
                    onPost = {}, onStampPick = {}, translations = translations, onTranslateComment = { _, _ -> },
                )
            }
        }
    }
    try {
        scene.frame()
        if (selecting && trace != null) stats["first.rowCommits"] = commits
        repeat(14) { scene.frame() }
        if (case == "hidden" || case == "removed") {
            tab = "empty"
            repeat(60) { scene.frame() }
            check(scene.visible("Empty"))
        }
        val frames = mutableListOf<Long>()
        println("ENTER")
        commits = 0
        trace?.beginUpdates()
        when (case) {
            "skeleton", "hidden", "removed" -> repeat(30) { scene.frame(frames) }
            "pill" -> repeat(20) {
                val fraction = (it + 1) * 0.02f
                pager.requestScrollToPage(0, fraction)
                scene.frame(frames)
                check(pager.currentPage == 0 && pager.currentPageOffsetFraction == fraction)
            }
            else -> repeat(10) { step ->
                when (case) {
                    "selection", "cards" -> selection.toggle(1L)
                    "draft" -> draft += "a"
                    else -> translations = mapOf((if (case == "reply") 25L else 1L) to "translation $step")
                }
                repeat(2) { scene.frame(frames) }
                when (case) {
                    "selection" -> check(scene.visible("1 ${step % 2 == 0}"))
                    "cards" -> check(scene.visible("Novel 1") && (trace == null || firstChecked == (step % 2 == 0)))
                    "draft" -> {
                        fun matches(node: SemanticsNode): Boolean =
                            node.config.getOrNull(SemanticsProperties.EditableText)?.text == draft || node.children.any(::matches)
                        check(scene.semanticsOwners.any { matches(it.unmergedRootSemanticsNode) })
                    }
                    else -> check(scene.visible("translation $step"))
                }
            }
        }
        trace?.finish(stats)
        if (selecting && trace != null) stats["repeat.rowCommits"] = commits
        stats.times("frame", frames)
    } finally {
        scene.close()
    }
    println("LEFT")
    delay(100)
    System.gc()
    delay(350)
    return stats
}

@OptIn(ExperimentalComposeUiApi::class)
class CommentTranslationRenderTest {
    @Test fun translatingACommentOrReplyDoesNotRebuildTheAuthor() = runBlocking(Dispatchers.Swing) {
        var avatars = 0
        val fields = object : CommentFields<Comment, Sticker> by SampleFields {
            override val Comment.authorIcon get() = author.avatar.also { avatars++ }
        }
        val root = Comment(1L, Creator(7L, "Author"), "Source", "2025-01-01", true, null)
        val comments = listOf(root)
        val replies = mapOf(1L to listOf(root.copy(id = 2L, text = "Reply", replies = false)))
        var translations by mutableStateOf(emptyMap<Long, String>())
        var pending by mutableStateOf(emptySet<Long>())
        val scene = ImageComposeScene(520, 560, Density(1f), coroutineContext = Dispatchers.Swing) {
            PixivReaderTheme(darkTheme = false) {
                fields.CommentListContent(
                    comments, 1, isLoading = false, isLoadingMore = false, hasMore = false, error = null,
                    replies = replies, repliesLoading = emptySet(), repliesFailed = emptySet(), expandedReplies = emptySet(),
                    draft = "", replyTarget = null, stamps = emptyList(), emptyText = "", readOnly = true,
                    onLoadComments = {}, onLoadMoreComments = {}, onOpenUser = {}, onReply = { _, _ -> },
                    onLoadReplies = {}, onRetryReplies = {}, onToggleRepliesExpanded = {}, onDraftChange = {},
                    onPost = {}, onStampPick = {}, translations = translations, translatingIds = pending,
                    onTranslateComment = { _, _ -> },
                )
            }
        }
        fun disabled(node: SemanticsNode): Boolean =
            SemanticsProperties.Disabled in node.config || node.children.any(::disabled)
        fun busy() = scene.semanticsOwners.any { disabled(it.unmergedRootSemanticsNode) }
        try {
            repeat(5) { scene.frame() }
            assertTrue(scene.visible("Source") && scene.visible("Reply") && !busy())
            val original = avatars
            assertTrue(original >= 2)
            pending = setOf(2L)
            repeat(3) { scene.frame() }
            assertTrue(busy())
            pending = emptySet()
            translations = mapOf(1L to "Result 1", 2L to "Result 2")
            repeat(3) { scene.frame() }
            assertTrue(scene.visible("Result 1") && scene.visible("Result 2") && !busy())
            translations = mapOf(1L to "  ", 2L to "Replacement")
            repeat(3) { scene.frame() }
            assertTrue(!scene.visible("Result 1") && !scene.visible("Result 2") && scene.visible("Replacement"))
            assertEquals(original, avatars)
        } finally {
            scene.close()
        }
    }
}
