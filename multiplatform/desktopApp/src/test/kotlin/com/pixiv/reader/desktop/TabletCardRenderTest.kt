package com.pixiv.reader.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.actions.CardMaskState
import com.pixiv.reader.core.ui.component.card.*
import com.pixiv.reader.core.ui.component.input.SelectionBatchBar
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.app.AuthorComment
import com.pixiv.reader.app.AuthorHeaders
import com.pixiv.reader.feature.user.ui.UserProfileRow
import com.pixiv.reader.feature.viewer.GifExportSheet
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalComposeUiApi::class)
class TabletCardRenderTest {
    @Test fun lightCards() = cards(false)
    @Test fun darkCards() = cards(true)

    private var frameTime = System.nanoTime()

    private fun ImageComposeScene.nodes(): List<SemanticsNode> = buildList {
        fun visit(node: SemanticsNode) {
            add(node)
            node.children.forEach(::visit)
        }
        semanticsOwners.forEach { visit(it.unmergedRootSemanticsNode) }
    }

    private fun ImageComposeScene.moveMouse(point: Offset) = run {
        sendPointerEvent(PointerEventType.Move, point, type = PointerType.Mouse)
        repeat(4) {
            frameTime += 100_000_000L
            render(frameTime).close()
        }
        render(frameTime).use { it.toComposeImageBitmap().toPixelMap() }
    }

    private fun ImageComposeScene.assertRoundedHover(label: String, bounds: Rect, exit: Offset = Offset.Zero) {
        val idle = moveMouse(Offset.Zero)
        val hovered = moveMouse(bounds.center)
        // 在上沿留白处确认悬停生效，同时检查圆角外的四个像素不被染色。
        val x = bounds.center.x.toInt()
        val y = bounds.top.toInt() + 3
        assertNotEquals("$label 悬停反馈未显示", idle[x, y], hovered[x, y])
        for (cx in listOf(bounds.left.toInt() + 1, bounds.right.toInt() - 2)) {
            for (cy in listOf(bounds.top.toInt() + 1, bounds.bottom.toInt() - 2)) {
                assertEquals("$label ($cx, $cy)", idle[cx, cy], hovered[cx, cy])
            }
        }
        assertEquals("$label 移出后仍有悬停反馈", idle[x, y], moveMouse(exit)[x, y])
    }

    @Test fun selectionActionsStayReachableInOneAndTwoRows() = runBlocking(Dispatchers.Swing) {
        for (actions in listOf(listOf("edit"), listOf("remove"), listOf("add"), listOf("download"),
            listOf("add", "download"), listOf("edit", "remove", "download"))) {
            val clicks = mutableListOf<String>()
            fun action(name: String): (() -> Unit)? = if (name in actions) ({ clicks += name }) else null
            val scene = ImageComposeScene(360, 160, Density(1f)) {
                PixivReaderTheme {
                    SelectionBatchBar(
                        2, false, onToggleSelectAll = { clicks += "all" }, onExit = { clicks += "exit" },
                        onAddBookmarks = action("add"), onDownload = action("download"),
                        onEditBookmarks = action("edit"), onRemoveBookmarks = action("remove"),
                    )
                }
            }
            try {
                repeat(3) { scene.render().close() }
                val buttons = scene.nodes().filter { SemanticsActions.OnClick in it.config }.map { it.boundsInRoot }
                assertEquals(actions.size + 2, buttons.size)
                val top = buttons.first().center.y
                for (bounds in buttons.drop(2)) {
                    if (actions.size == 1) assertEquals(top, bounds.center.y, 1f)
                    else assertTrue(bounds.top >= buttons.first().bottom)
                }
                for (bounds in buttons) {
                    scene.sendPointerEvent(PointerEventType.Press, bounds.center, type = PointerType.Mouse)
                    scene.sendPointerEvent(PointerEventType.Release, bounds.center, type = PointerType.Mouse)
                }
                assertEquals(listOf("exit", "all") + actions, clicks)
            } finally {
                scene.close()
            }
        }
    }

    @Test fun commentLinksAndSortHaveIndependentFeedback() = runBlocking(Dispatchers.Swing) {
        val events = mutableListOf<String>()
        val scene = ImageComposeScene(380, 210, Density(1f)) {
            PixivReaderTheme { Surface { AuthorComment { events += it } } }
        }
        try {
            repeat(3) { scene.render().close() }
            val buttons = scene.nodes().filter { SemanticsActions.OnClick in it.config }.map { it.boundsInRoot }
            assertEquals(4, buttons.size)
            val (back, sort, avatar, name) = buttons
            assertTrue(back.right < sort.left)
            for ((label, bounds) in listOf("返回" to back, "排序" to sort, "头像" to avatar, "昵称" to name)) {
                scene.assertRoundedHover(label, bounds)
                scene.sendPointerEvent(PointerEventType.Press, bounds.center, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Release, bounds.center, type = PointerType.Mouse)
            }
            assertEquals(listOf("back", "sort", "user:123", "user:123"), events)
        } finally {
            scene.close()
        }
    }

    @Test fun ownCommentKeepsLongPressWithoutHighlightingTheWholeRow() = runBlocking(Dispatchers.Swing) {
        val events = mutableListOf<String>()
        val scene = ImageComposeScene(380, 340, Density(1f)) {
            PixivReaderTheme(darkTheme = true) { Surface { AuthorComment(isMine = true) { events += it } } }
        }
        try {
            repeat(3) { scene.render().close() }
            val nodes = scene.nodes()
            val comment = nodes.single { SemanticsActions.OnLongClick in it.config }
            val avatar = nodes.single { node ->
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == "S" }
            }.boundsInRoot
            val sample = comment.boundsInRoot.center
            val idle = scene.moveMouse(Offset.Zero)
            val hovered = scene.moveMouse(avatar.center)
            assertEquals(idle[sample.x.toInt(), sample.y.toInt()], hovered[sample.x.toInt(), sample.y.toInt()])
            assertTrue(comment.config[SemanticsActions.OnLongClick].action!!())
            repeat(3) { scene.render().close() }
            assertTrue(scene.nodes().any { SemanticsProperties.IsDialog in it.config })
            assertTrue(events.isEmpty())
        } finally {
            scene.close()
        }
    }

    @Test fun profileActionsKeepEqualTargetsAndSeparatePrivateFollow() = runBlocking(Dispatchers.Swing) {
        val calls = mutableListOf<String>()
        val busy = mutableStateOf(false)
        val scene = ImageComposeScene(520, 120, Density(1f)) {
            PixivReaderTheme {
                UserProfileRow(
                    user = AuthorInfo(41, "A", "alice", null, null), isSelf = false,
                    isFollowed = busy.value, isFollowing = busy.value, isBlocked = busy.value, isBlocking = false,
                    onToggleFollow = { calls += "follow" }, onFollowPrivately = { calls += "private" },
                    onToggleBlock = { calls += "block" }, onOpenAvatar = {},
                )
            }
        }
        try {
            for (waiting in listOf(false, true)) {
                busy.value = waiting
                repeat(4) { scene.render().close() }
                val buttons = scene.nodes().filter { SemanticsActions.OnClick in it.config }
                val follow = buttons.single { SemanticsActions.OnLongClick in it.config }
                val block = buttons.single { it.boundsInRoot.left >= follow.boundsInRoot.right }
                assertEquals(follow.boundsInRoot.size, block.boundsInRoot.size)
                assertEquals(waiting, SemanticsProperties.Disabled in follow.config)
                assertTrue(SemanticsProperties.Disabled !in block.config)
                if (!waiting) {
                    assertTrue(follow.config[SemanticsActions.OnClick].action!!.invoke())
                    assertTrue(follow.config[SemanticsActions.OnLongClick].action!!.invoke())
                }
                assertTrue(block.config[SemanticsActions.OnClick].action!!.invoke())
            }
            assertEquals(listOf("follow", "private", "block", "block"), calls)
        } finally {
            scene.close()
        }
    }

    @Test fun creatorHoverReturnsAfterLeavingFollow() = runBlocking(Dispatchers.Swing) {
        val events = mutableListOf<String>()
        val scene = ImageComposeScene(380, 128, Density(1f)) {
            PixivReaderTheme {
                Column(Modifier.padding(12.dp)) {
                    CreatorProfileLayout(CreatorProfile(1L, "Sora", null), false, { events += "follow" }, { events += "profile" })
                }
            }
        }
        try {
            repeat(3) { scene.render().close() }
            val (card, follow) = scene.nodes().filter { SemanticsActions.OnClick in it.config }.map { it.boundsInRoot }
            val x = card.center.x.toInt()
            val y = card.top.toInt() + 5
            val idle = scene.moveMouse(Offset.Zero)
            val active = scene.moveMouse(card.center)
            assertNotEquals(idle[x, y], active[x, y])
            val button = scene.moveMouse(follow.center)
            assertEquals(idle[x, y], button[x, y])
            val bx = follow.center.x.toInt()
            val by = follow.top.toInt() + 5
            assertNotEquals(idle[bx, by], button[bx, by])
            assertEquals(active[x, y], scene.moveMouse(card.center)[x, y])
            for (target in listOf(follow, card)) {
                scene.sendPointerEvent(PointerEventType.Press, target.center, type = PointerType.Mouse)
                scene.sendPointerEvent(PointerEventType.Release, target.center, type = PointerType.Mouse)
            }
            assertEquals(listOf("follow", "profile"), events)
        } finally {
            scene.close()
        }
    }

    @Test fun sheetHandleKeepsItsTargetWithoutHighlightingTheCorners() = runBlocking(Dispatchers.Swing) {
        val scene = ImageComposeScene(420, 620, Density(1f)) {
            PixivReaderTheme { GifExportSheet({}, {}, {}) }
        }
        try {
            repeat(3) { scene.moveMouse(Offset.Zero) }
            val buttons = scene.nodes().filter { SemanticsActions.OnClick in it.config }.map { it.boundsInRoot }
            val handle = buttons.single { it.width == 32f && it.height == 48f }
            val idle = scene.moveMouse(Offset.Zero)
            val hovered = scene.moveMouse(handle.center)
            val x = handle.center.x.toInt()
            val y = handle.center.y.toInt() + 6
            assertNotEquals(idle[x, y], hovered[x, y])
            for (cx in listOf(handle.left.toInt() + 1, handle.right.toInt() - 2)) {
                for (cy in listOf(handle.top.toInt() + 1, handle.bottom.toInt() - 2)) {
                    assertEquals(idle[cx, cy], hovered[cx, cy])
                }
            }
            scene.assertRoundedHover("导出选项", buttons.first { it.width > 200f && it.height < 100f })
            val start = handle.center
            scene.sendPointerEvent(PointerEventType.Press, start, type = PointerType.Touch)
            repeat(5) { step ->
                val point = start + Offset(0f, 18f * (step + 1))
                scene.sendPointerEvent(PointerEventType.Move, point, type = PointerType.Touch)
                frameTime += 16_000_000L
                scene.render(frameTime).close()
            }
            val moved = scene.nodes().single {
                SemanticsActions.OnClick in it.config && it.boundsInRoot.size == handle.size
            }.boundsInRoot
            scene.sendPointerEvent(PointerEventType.Release, start + Offset(0f, 90f), type = PointerType.Touch)
            assertTrue("触摸拖动手柄未带动面板", moved.top > handle.top)
        } finally {
            scene.close()
        }
    }

    @Test fun novelAuthorHoverFitsTheLinkAndLeavesFollowSeparate() = runBlocking(Dispatchers.Swing) {
        for (dark in listOf(false, true)) {
            val events = mutableListOf<String>()
            val author = if (dark) "Alice".repeat(12) else "Alice"
            val scene = ImageComposeScene(if (dark) 280 else 400, 800, Density(1f)) {
                PixivReaderTheme(darkTheme = dark) {
                    Surface { AuthorHeaders(author) { events.add(it) } }
                }
            }
            try {
                repeat(3) { scene.render().close() }
                val nodes = scene.nodes()
                val buttons = nodes.filter { SemanticsActions.OnClick in it.config }.map { it.boundsInRoot }
                for (name in listOf(author, "Bob", "Cora")) {
                    val text = nodes.first { node ->
                        node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == name }
                    }.boundsInRoot
                    val link = buttons.single { it.contains(text.center) }
                    val follow = buttons.single { it.left >= link.right && text.center.y in it.top..it.bottom }
                    val gap = Offset((link.right + follow.left) / 2, link.center.y)
                    assertTrue("$name 挤占关注按钮", follow.left > link.right && follow.width > 0)
                    assertTrue("$name 高亮延伸到关注按钮", link.right - text.right <= link.height)
                    scene.assertRoundedHover(name, link, gap)
                    scene.assertRoundedHover("关注 $name", follow, gap)
                    for (point in listOf(Offset(link.left + 12, link.center.y), follow.center)) {
                        scene.sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse)
                        scene.sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse)
                    }
                }
                assertEquals(listOf("user:7", "follow", "series", "follow", "user:8", "follow"), events)
            } finally {
                scene.close()
            }
        }
    }

    /** 和 Android TabletCardUiTest 使用同一组无网络样例及 760 × 480 的有效内容区。 */
    private fun cards(dark: Boolean) = runBlocking(Dispatchers.Swing) {
        val tags = listOf("sky", "sea", "tree", "wind", "cloud", "sun")
        val novel = NovelCardData(
            id = 42L, title = "A voyage to the sea", coverUrl = null, authorId = 7L, authorName = "Bob",
            authorAvatarUrl = null, publishDate = "2026-03-15", seriesTitle = "Voyages", seriesId = 43L,
            favoriteCount = 235, wordCount = 1234, tags = tags,
        )
        val title = "Long illustration title on two lines"
        val selecting = mutableStateOf(false)
        var event = ""
        val initial = Locale.getDefault()
        Locale.setDefault(Locale.US)
        val scene = ImageComposeScene(width = 760, height = 480, density = Density(1f)) {
            ProvideTabletFonts() {
                PixivReaderTheme(darkTheme = dark) {
                    Surface(Modifier.size(760.dp, 480.dp)) {
                        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            IllustCardLayout(
                                title, null, 4f / 5, 150.dp, CardAuthor("Alice", null), tags,
                                resources = pixivCardResources,
                                isAi = true, pageCount = 3, bookmarkCount = "731",
                                block = CardBlockGesture(CardMaskState.NONE, { event = "illust" }, { event = "menu" }),
                                bookmark = CardBookmark(true, { event = "heart" }, { event = "options" }),
                                onOpenAuthor = { event = "author" }, onTagClick = { event = "illust:$it" },
                                selectionMode = selecting.value, onToggleSelect = { event = "illustSelected" },
                                modifier = Modifier.width(196.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                repeat(2) { index ->
                                    val select = index == 1
                                    NovelCardLayout(
                                        resources = pixivCardResources,
                                        novel = if (select) novel.copy(id = 44L, title = "Selected", tags = emptyList()) else novel,
                                        block = CardBlockGesture(CardMaskState.NONE, { event = "novel" }, null),
                                        bookmark = CardBookmark(false, {}), favoriteCount = "235", wordCount = "1.2K",
                                        onOpenAuthor = { event = "writer" }, onTagClick = { event = "novel:$it" },
                                        onSeriesClick = { event = "series:$it" }, selectionMode = select, selected = select,
                                        onToggleSelect = { event = "select" },
                                    ) {}
                                }
                            }
                        }
                    }
                }
            }
        }
        try {
            repeat(4) { scene.render().close() }
            scene.render().use { image ->
                requireNotNull(image.encodeToData()).use { data ->
                    val folder = File("build/reports/previews").apply { mkdirs() }
                    val name = if (dark) "cards-dark" else "cards-light"
                    File(folder, "$name.png").writeBytes(data.bytes)
                    checkTabletGeometry(File(folder, "$name.tsv"), scene.semanticsOwners.first().unmergedRootSemanticsNode)
                }
            }
            val nodes = scene.nodes()
            fun node(label: String) = nodes.first {
                it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { text -> text.text == label } ||
                    label in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            }
            fun tap(label: String, expected: String, long: Boolean = false) {
                val action = if (long) SemanticsActions.OnLongClick else SemanticsActions.OnClick
                val click = generateSequence(node(label)) { it.parent }
                    .mapNotNull { it.config.getOrNull(action)?.action }.first()
                assertTrue(click())
                assertEquals(expected, event)
            }
            val heart = node("Unfavorite").boundsInRoot
            val count = node("731").boundsInRoot
            assertTrue(heart.center.x > 150f && heart.center.y < 60f)
            assertTrue(count.center.x > 150f && count.center.y > 210f)
            assertTrue(node(title).boundsInRoot.height > 28f)
            assertTrue(node("+3").boundsInRoot.top > node("Alice").boundsInRoot.bottom)
            assertTrue(node("+1").boundsInRoot.left > 220f)

            for (label in listOf(novel.title, "Selected")) {
                val card = generateSequence(node(label)) { it.parent }
                    .first { SemanticsActions.OnClick in it.config }.boundsInRoot
                scene.assertRoundedHover(label, card)
            }
            assertEquals("", event)
            tap(novel.title, "novel")
            tap("Bob", "writer")
            tap("2026-03-15", "novel")
            val selectedAuthor = nodes.last { it.config.getOrNull(SemanticsProperties.Text).orEmpty().any { t -> t.text == "Bob" } }
            val select = generateSequence(selectedAuthor) { it.parent }
                .first { SemanticsActions.OnClick in it.config }
            assertTrue(select.config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals("select", event)
            tap("Alice", "author")
            tap("#cloud", "novel:cloud")
            tap("Selected", "select")
            tap(title, "illust")
            tap(title, "menu", long = true)
            tap("Unfavorite", "heart")
            tap("Unfavorite", "options", long = true)
            selecting.value = true
            repeat(4) { scene.render().close() }
            val changed = scene.nodes()
            for (label in listOf("Alice", "#sky", "Selected")) {
                val target = changed.first { item ->
                    item.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }
                }
                val action = generateSequence(target) { it.parent }.first { SemanticsActions.OnClick in it.config }
                event = ""
                assertTrue(action.config[SemanticsActions.OnClick].action!!.invoke())
                assertEquals(label, if (label == "Selected") "select" else "illustSelected", event)
                assertEquals(label, label == "Selected", action.config.getOrNull(SemanticsProperties.Selected))
                assertTrue(label, SemanticsActions.OnLongClick !in action.config)
            }
        } finally {
            scene.close()
            Locale.setDefault(initial)
        }
    }
}
