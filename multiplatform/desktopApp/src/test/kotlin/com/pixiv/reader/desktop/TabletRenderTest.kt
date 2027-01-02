package com.pixiv.reader.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.component.card.seriesInfo
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.image.UgoiraFrameContent
import com.pixiv.reader.core.ui.component.layout.KeepAliveTabContainer
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.PagerTabs
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.LoadMoreItem
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.mainNavigationItems
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.novel.ui.NovelDetailLayout
import com.pixiv.reader.feature.novel.ui.NovelDetailSkeleton
import com.pixiv.reader.feature.viewer.ViewerChrome
import com.pixiv.reader.feature.viewer.ViewerFrame
import com.pixiv.reader.feature.viewer.rememberViewerPull
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.design.BackStack
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.shared.design.LocalBackStack
import com.pixiv.reader.shared.design.TabletScaffold
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.me_thumb_quality_large
import com.pixiv.reader.shared.resources.me_thumb_quality_medium
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing

@OptIn(ExperimentalComposeUiApi::class)
class TabletRenderTest {
    private fun ImageComposeScene.nodesWithRole(role: Role): List<SemanticsNode> = buildList {
        fun collect(node: SemanticsNode) {
            if (node.config.getOrNull(SemanticsProperties.Role) == role) add(node)
            node.children.forEach(::collect)
        }
        semanticsOwners.forEach { collect(it.unmergedRootSemanticsNode) }
    }

    @Test fun manualRetryDoesNotAutomaticallyRequestTheSameFooterAgain() = runBlocking(Dispatchers.Swing) {
        val failure = mutableStateOf<String?>("offline")
        var calls = 0
        val scene = ImageComposeScene(360, 90, Density(1f)) {
            PixivReaderTheme {
                LoadMoreItem(false, { calls++; failure.value = null }, error = failure.value)
            }
        }
        try {
            repeat(3) { scene.render().close() }
            assertEquals(0, calls)
            val button = scene.nodesWithRole(Role.Button).single()
            assertTrue(button.config[SemanticsActions.OnClick].action!!.invoke())
            repeat(4) { scene.render().close() }
            assertEquals(1, calls)
        } finally {
            scene.close()
        }
    }

    @Test fun replacingTheListRestartsPrefetchAtEqualCounts() = runBlocking(Dispatchers.Swing) {
        val state = mutableStateOf(LazyListState())
        val seen = mutableListOf<LazyListState>()
        val scene = ImageComposeScene(200, 100, Density(1f)) {
            val list = state.value
            LazyListPrefetchEffect(list, 1, true, false, null, { seen += list })
            LazyColumn(state = list) { item { Text("1") } }
        }
        try {
            repeat(4) { scene.render().close() }
            assertEquals(listOf(state.value), seen)
            val first = state.value
            state.value = LazyListState()
            repeat(4) { scene.render().close() }
            assertEquals(listOf(first, state.value), seen)
        } finally {
            scene.close()
        }
    }

    @Composable
    private fun SeriesRow(summaries: State<Map<Long, SeriesDetailInfo>>, index: Int, onCommit: (String?) -> Unit) {
        val info = summaries.seriesInfo(index.toLong())
        SideEffect { onCommit(info?.caption) }
    }

    @Test fun seriesBatchesOnlyCommitMatchingRows() = runBlocking(Dispatchers.Swing) {
        val summaries = mutableStateOf(emptyMap<Long, SeriesDetailInfo>())
        val commits = IntArray(8)
        val captions = arrayOfNulls<String>(8)
        val scene = ImageComposeScene(64, 64, Density(1f)) {
            repeat(commits.size) { index ->
                SeriesRow(summaries, index) { caption ->
                    commits[index]++
                    captions[index] = caption
                }
            }
        }
        try {
            scene.render().close()
            for (id in listOf(2L, 7L, 2L, 9L)) {
                summaries.value += id to SeriesDetailInfo(null, "batch ${commits.sum()}", null)
                scene.render().close()
            }
            assertEquals(listOf(1, 1, 3, 1, 1, 1, 1, 2), commits.toList())
            assertEquals("batch 10", captions[2])
            summaries.value = emptyMap()
            scene.render().close()
            assertTrue(captions.all { it == null })
        } finally {
            scene.close()
        }
    }

    @Test fun frameDrawingPreservesTransparencyAndFitsNewSize() = runBlocking(Dispatchers.Swing) {
        fun red(width: Int) = ImageBitmap(width, 4).also {
            Canvas(it).drawRect(0f, 0f, width.toFloat(), 4f, Paint().apply { color = Color.Red })
        }
        val frame = mutableStateOf<ImageBitmap?>(null)
        val scale = mutableStateOf(ContentScale.Fit)
        val scene = ImageComposeScene(80, 80, Density(1f)) {
            UgoiraFrameContent(frame, Modifier.fillMaxSize().background(Color.Blue), scale.value, "animation")
        }
        fun pixel(y: Int) = scene.render().use { it.toComposeImageBitmap().toPixelMap()[40, y] }
        try {
            assertEquals(Color.Blue, pixel(40))
            frame.value = red(4)
            assertEquals(Color.Red, pixel(40))
            assertEquals(listOf("animation"), scene.nodesWithRole(Role.Image).single().config[SemanticsProperties.ContentDescription])
            frame.value = ImageBitmap(4, 4)
            assertEquals(Color.Blue, pixel(40))
            frame.value = red(8)
            assertEquals(Color.Blue, pixel(5))
            assertEquals(Color.Red, pixel(40))
            scale.value = ContentScale.Crop
            assertEquals(Color.Red, pixel(5))
        } finally {
            scene.close()
        }
    }

    @Test fun skeletonOutlinesMatchClippedBlocksAndUpdateWithoutRecomposition() = runBlocking(Dispatchers.Swing) {
        val shapes = listOf(AppShapes.tiny, AppShapes.cardLargeTop, AppShapes.card, AppShapes.pill, AppShapes.circle)
        val pulse = mutableStateOf(Color.Red)
        var commits = 0
        val scene = ImageComposeScene(160, shapes.size * 32, Density(1f)) {
            SideEffect { commits++ }
            Column {
                val block = Modifier.size(80.dp, 32.dp)
                val color = { pulse.value }
                shapes.forEach { shape ->
                    Row {
                        SkeletonBlock(block.clip(shape), color)
                        SkeletonBlock(block, color, shape)
                    }
                }
            }
        }
        try {
            for (fill in listOf(Color.Red, Color.Blue.copy(alpha = 0.5f))) {
                pulse.value = fill
                val pixels = scene.render().use { it.toComposeImageBitmap().toPixelMap() }
                for (row in shapes.indices) {
                    val y = row * 32
                    assertEquals(0f, pixels[80, y].alpha, 0f)
                    assertEquals(fill, pixels[120, y + 16])
                    assertEquals(row == 1, pixels[80, y + 31].alpha > 0f)
                    for (j in y until y + 32) for (i in 0 until 80) {
                        assertEquals(pixels[i, j], pixels[i + 80, j])
                    }
                }
                assertEquals(1, commits)
            }
        } finally {
            scene.close()
        }
    }

    @Test fun novelDetailsLimitTheBodyWidthWhileTheCoverStaysFullWidth() = runBlocking(Dispatchers.Swing) {
        for (width in listOf(390, 600, 760, 1280)) {
            var cover = Rect.Zero
            var body = Rect.Zero
            val tablet = width >= 600
            val scene = ImageComposeScene(width, 700, Density(1f), coroutineContext = Dispatchers.Swing) {
                PixivReaderTheme {
                    NovelDetailLayout(
                        useTabletLayout = tablet, tocMaxHeight = 300.dp, seriesNovels = emptyList(),
                        seriesId = null, currentNovelId = 31L, onOpenSeries = {}, onOpenNovel = {}, onBack = {},
                        banner = { height ->
                            Box(Modifier.fillMaxWidth().height(height).onGloballyPositioned { cover = it.boundsInRoot() })
                        },
                    ) {
                        Box(Modifier.fillMaxWidth().height(20.dp).onGloballyPositioned { body = it.boundsInRoot() })
                    }
                }
            }
            try {
                repeat(3) { scene.render().close() }
                val top = if (tablet) 360f else 280f
                val inset = ((width - MAX_CONTENT_WIDTH_DP) / 2f).coerceAtLeast(0f)
                assertEquals(Rect(0f, 0f, width.toFloat(), top), cover)
                assertEquals(Rect(inset, top, width - inset, top + 20f), body)
            } finally {
                scene.close()
            }
            val loading = ImageComposeScene(width, 700, Density(1f)) {
                PixivReaderTheme { NovelDetailSkeleton(useTabletLayout = tablet) }
            }
            try {
                val pixels = loading.render().use { it.toComposeImageBitmap().toPixelMap() }
                val start = body.top.toInt()
                val x = body.left.toInt()
                assertTrue(pixels[width / 2, start - 1].alpha > 0f)
                assertEquals(0f, pixels[width / 2, start + 1].alpha, 0f)
                assertEquals(0f, pixels[x + 2, start + 25].alpha, 0f)
                assertTrue(pixels[x + 20, start + 25].alpha > 0f)
            } finally {
                loading.close()
            }
        }
    }

    @Test fun hiddenSkeletonStopsAndResumesInPlace() = runBlocking(Dispatchers.Swing) {
        val active = mutableStateOf("loading")
        var mounts = 0
        val scene = ImageComposeScene(64, 64, Density(1f)) {
            PixivReaderTheme(darkTheme = false) {
                KeepAliveTabContainer(listOf("loading", "other"), active.value, emptyMap(), { _, _, content -> content() }) {
                    if (it == "loading") {
                        remember { ++mounts }
                        SkeletonBlock(Modifier.fillMaxSize(), skeletonPulseColor())
                    }
                }
            }
        }
        var time = 0L
        suspend fun sample(): Color {
            delay(1)
            time += 32_000_000L
            return scene.render(time).use { it.toComposeImageBitmap().toPixelMap()[32, 32] }
        }
        try {
            assertTrue(List(15) { sample() }.distinct().size > 2)
            active.value = "other"
            repeat(50) { sample() }
            assertTrue(!scene.hasInvalidations())
            active.value = "loading"
            repeat(50) { sample() }
            assertTrue(List(15) { sample() }.distinct().size > 2)
            assertEquals(1, mounts)
        } finally {
            scene.close()
        }
    }

    @Test fun viewerMenuExposesSelectionAndRunsEachActionOnce() = runBlocking(Dispatchers.Swing) {
        val calls = mutableListOf<String>()
        val orientation = mutableStateOf(ViewerOrientation.HORIZONTAL)
        val volume = mutableStateOf(true)
        val scene = ImageComposeScene(600, 700, Density(1f)) {
            PixivReaderTheme {
                Box(Modifier.fillMaxSize()) {
                    ViewerChrome(
                        illustId = 1L, title = "1", currentIndex = 0, pageCount = 2,
                        showBars = true, menuExpanded = true, scrubberExpanded = false,
                        isBookmarked = false, isOriginal = false, isGif = false, orientation = orientation.value,
                        tapPaging = false, volumeKeyPaging = true, remoteActions = false, canWallpaper = false,
                        onBack = {}, onOpenMenu = {}, onDismissMenu = { calls += "close" },
                        onToggleScrubber = {}, onBookmark = {}, onEditBookmark = {}, onDownloadCurrent = {},
                        onWallpaper = {}, onOriginal = {}, onJumpToPage = {}, preview = {}, menuExtras = {},
                        onOrientation = { orientation.value = it; calls += it.name },
                        onTapPaging = { calls += "tap $it" },
                        onVolumeKeyPaging = if (volume.value) ({ calls += "volume $it" }) else null,
                    )
                }
            }
        }
        fun choices(): List<SemanticsNode> = buildList {
            fun collect(node: SemanticsNode) {
                if (node.config.getOrNull(SemanticsProperties.Selected) != null) add(node)
                node.children.forEach(::collect)
            }
            scene.semanticsOwners.forEach { collect(it.unmergedRootSemanticsNode) }
        }
        try {
            repeat(5) { scene.render().close() }
            val items = choices()
            assertEquals(listOf(true, false, false, true, false), items.map { it.config[SemanticsProperties.Selected] })
            for (index in listOf(3, 4, 2)) assertTrue(items[index].config[SemanticsActions.OnClick].action!!.invoke())
            assertEquals(listOf("close", "volume false", "close", "tap true", "close", "SEAMLESS"), calls)
            volume.value = false
            repeat(4) { scene.render().close() }
            assertEquals(listOf(false, false, true), choices().map { it.config[SemanticsProperties.Selected] })
        } finally {
            scene.close()
        }
    }

    @Test fun viewerPullChangesScrimWithoutRebuildingContent() = runBlocking(Dispatchers.Swing) {
        var dismissed = 0
        val dragging = mutableListOf<Boolean>()
        var commits = 0
        val scene = ImageComposeScene(320, 480, Density(1f)) {
            PixivReaderTheme {
                val pull = rememberViewerPull(true) { dismissed++ }
                ViewerFrame(pull, content = { SideEffect { commits++ } }) {
                    val active = pull.dragging
                    SideEffect { dragging.add(active) }
                }
            }
        }
        var time = 0L
        suspend fun sample(type: PointerEventType, y: Float): Float {
            time += 100
            scene.sendPointerEvent(type, Offset(150f, y), timeMillis = time, type = PointerType.Touch)
            delay(1)
            return scene.render(time * 1_000_000L).use { it.toComposeImageBitmap().toPixelMap()[10, 10].alpha }
        }
        try {
            scene.render().close()
            val rest = sample(PointerEventType.Press, 60f)
            val start = sample(PointerEventType.Move, 100f)
            val middle = sample(PointerEventType.Move, 140f)
            val end = sample(PointerEventType.Move, 220f)
            assertTrue("遮罩透明度 $rest $start $middle $end", rest > start && start > middle && middle > end)
            assertEquals(1, commits)
            sample(PointerEventType.Release, 220f)
            assertEquals(1, dismissed)
            assertEquals(listOf(false, true, false), dragging)
        } finally {
            scene.close()
        }
    }

    @Test fun readerEditsKeepDesktopSettingsAndBackupSeparate() {
        val saved = Preferences()
        val changed = saved.copy(readerWeight = 800, readerBrightness = .5f, readerSize = 25)
        assertEquals(saved.settings, changed.settings)
        assertEquals(800, changed.settingsFields().readerFontWeight)
        assertEquals(25f, changed.readerPreferences().fontSize)
        assertTrue(saved.settings != changed.copy(autoWallpaper = true).settings)
        assertTrue(saved.settings != changed.copy(viewerTapPaging = true).settings)
    }

    @Test fun indicatorsFollowPartialPageBeforeSelectionChanges() = runBlocking(Dispatchers.Swing) {
        val labels = listOf(Res.string.me_thumb_quality_medium, Res.string.me_thumb_quality_large)
        lateinit var pager: PagerState
        val scene = ImageComposeScene(540, 96, Density(1f)) {
            PixivReaderTheme(darkTheme = false) {
                pager = rememberPagerState(initialPageOffsetFraction = 0.4f) { labels.size }
                Column {
                    PagerTabs(pager, labels, {}, scrollable = true)
                    PillSegmentedRow(labels.mapIndexed { i, label -> i to label }, pager.currentPage, {}, pagerState = pager)
                }
            }
        }
        try {
            repeat(3) { scene.render().close() }
            val (first, second) = scene.nodesWithRole(Role.Tab).map { it.boundsInRoot }
            val pixels = scene.render().use { it.toComposeImageBitmap().toPixelMap() }
            // 按实测标签中心取样，防止滚动行再次叠加居中偏移。
            val x = first.center.x + (second.center.x - first.center.x) * 0.4f
            val y = first.bottom.toInt() - 2
            assertEquals(pixels[first.center.x.toInt(), y], pixels[second.center.x.toInt(), y])
            assertTrue(pixels[x.toInt(), y] != pixels[first.center.x.toInt(), y])
            // 英文 Standard 会覆盖中线取样点。在滑块上半部比较两格底色和两端轨道。
            val button = scene.nodesWithRole(Role.RadioButton).first().boundsInRoot
            val trackY = (button.top + button.height / 4).toInt()
            assertEquals(pixels[160, trackY], pixels[320, trackY])
            assertTrue(pixels[64, trackY] != pixels[160, trackY])
            assertEquals(pixels[64, trackY], pixels[444, trackY])
            pager.requestScrollToPage(0, 0.05f)
            val moved = scene.render().use { it.toComposeImageBitmap().toPixelMap() }
            assertEquals(pixels[160, trackY], moved[64, trackY])
            assertEquals(pixels[64, trackY], moved[320, trackY])
            pager.requestScrollToPage(1, 0f)
            repeat(2) { scene.render().close() }
            assertEquals(listOf(false, true), scene.nodesWithRole(Role.RadioButton).map { it.config[SemanticsProperties.Selected] })
        } finally {
            scene.close()
        }
    }

    @Test fun floatingNavigationRespectsBreakpointsAndShortWindows() = runBlocking(Dispatchers.Swing) {
        val items = mainNavigationItems("Home", "Artworks", "Novels", "Following", "Me")
        for ((width, height) in listOf(390 to 800, 599 to 440, 600 to 360, 839 to 420, 840 to 800, 1280 to 800)) {
            var padding = 0.dp
            val scene = ImageComposeScene(width, height, Density(1f, 1.3f)) {
                ProvideTabletFonts {
                    PixivReaderTheme(darkTheme = width >= 840) {
                        AdaptiveNavScaffold(items, "novel_tab", {}, navBarStyle = BottomNavBarStyle.FLOATING_CAPSULE) {
                            val bottom = LocalNavBarBottomPadding.current
                            SideEffect { padding = bottom }
                        }
                    }
                }
            }
            try {
                repeat(4) { scene.render().close() }
                assertTrue("悬浮胶囊不应显示展开按钮", scene.nodesWithRole(Role.Button).isEmpty())
                val tabs = scene.nodesWithRole(Role.Tab)
                assertEquals(items.size, tabs.size)
                assertEquals(listOf(2), tabs.indices.filter { tabs[it].config.getOrNull(SemanticsProperties.Selected) == true })
                val bounds = tabs.map { it.boundsInRoot }
                assertTrue("$width × $height $bounds", bounds.all { it.width >= 48 && it.height >= 48 })
                if (width < 600) {
                    assertEquals(76.dp, padding)
                    assertTrue(bounds.zipWithNext().all { (a, b) -> a.right <= b.left })
                } else {
                    assertEquals(0.dp, padding)
                    assertTrue(bounds.zipWithNext().all { (a, b) -> a.bottom <= b.top })
                    assertTrue(bounds.all { it.center.x == 48f && it.top >= 8f && it.bottom <= height - 8f })
                    assertEquals(300f, bounds.last().bottom - bounds.first().top, 1f)
                    assertEquals(height / 2f, (bounds.first().top + bounds.last().bottom) / 2, 1f)
                }
            } finally {
                scene.close()
            }
        }
    }

    @Test fun shortWindowKeepsTheMenuOnlyForTheDockedRail() = runBlocking(Dispatchers.Swing) {
        val items = mainNavigationItems("首页", "作品", "小说", "关注", "我的")
        val style = mutableStateOf(BottomNavBarStyle.DOCKED)
        val scene = ImageComposeScene(840, 360, Density(1f), coroutineContext = Dispatchers.Swing) {
            PixivReaderTheme {
                AdaptiveNavScaffold(items, "me_tab", {}, navBarStyle = style.value) {}
            }
        }
        suspend fun toggle() {
            val menu = scene.nodesWithRole(Role.Button).single().boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Press, menu, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Release, menu, type = PointerType.Mouse)
            repeat(32) {
                scene.render(System.nanoTime()).close()
                delay(16)
            }
        }
        try {
            repeat(3) { scene.render(System.nanoTime()).close() }
            val initial = scene.nodesWithRole(Role.Tab).last().boundsInRoot
            toggle()
            val expanded = scene.nodesWithRole(Role.Tab)
            assertEquals(items.size, expanded.size)
            val last = expanded.last().boundsInRoot
            assertTrue("展开后应显示完整的最后一项 $last", last.width > initial.width && last.height >= 48f)
            assertEquals(true, expanded.last().config[SemanticsProperties.Selected])
            toggle()
            assertEquals(initial, scene.nodesWithRole(Role.Tab).last().boundsInRoot)
            toggle()
            // 矮窗口中菜单位置与胶囊首项重叠，移开鼠标再测量未悬停的页签。
            scene.sendPointerEvent(PointerEventType.Move, Offset(420f, 180f), type = PointerType.Mouse)
            style.value = BottomNavBarStyle.FLOATING_CAPSULE
            repeat(3) { scene.render(System.nanoTime()).close() }
            assertTrue(scene.nodesWithRole(Role.Button).isEmpty())
            val floating = scene.nodesWithRole(Role.Tab)
            assertEquals(items.size, floating.size)
            assertEquals(true, floating.last().config[SemanticsProperties.Selected])
            val bounds = floating.map { it.boundsInRoot }
            assertTrue("切换后胶囊位置与高度 $bounds", bounds.all { it.center.x == 48f && it.height == 60f })
        } finally {
            scene.close()
        }
    }

    @Test fun floatingRailAcceptsMouseAndKeyboardWithoutDuplicateNavigation() = runBlocking(Dispatchers.Swing) {
        val items = mainNavigationItems("首页", "作品", "小说", "关注", "我的")
        val selections = mutableListOf<String>()
        val selected = mutableStateOf("home_tab")
        val scene = ImageComposeScene(840, 600, Density(1f)) {
            PixivReaderTheme {
                AdaptiveNavScaffold(
                    items, selected.value, { selected.value = it; selections.add(it) },
                    navBarStyle = BottomNavBarStyle.FLOATING_CAPSULE,
                ) {}
            }
        }
        // 离屏场景没有原生窗口，按键只在测试内构造。
        @OptIn(InternalComposeUiApi::class)
        fun key(key: Key) {
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
            scene.render().close()
        }
        try {
            repeat(3) { scene.render().close() }
            val target = scene.nodesWithRole(Role.Tab)[2].boundsInRoot.center
            scene.sendPointerEvent(PointerEventType.Move, target, type = PointerType.Mouse)
            scene.render().close()
            assertTrue(selections.isEmpty())
            scene.sendPointerEvent(PointerEventType.Press, target, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Release, target, type = PointerType.Mouse)
            scene.render().close()
            assertEquals(listOf("novel_tab"), selections)
            scene.sendPointerEvent(PointerEventType.Press, target, type = PointerType.Mouse)
            val outside = target + Offset(80f, 0f)
            scene.sendPointerEvent(PointerEventType.Move, outside, type = PointerType.Mouse)
            scene.sendPointerEvent(PointerEventType.Release, outside, type = PointerType.Mouse)
            assertEquals(1, selections.size)
            assertTrue(scene.nodesWithRole(Role.Tab)[2].config[SemanticsActions.RequestFocus].action!!.invoke())
            scene.render().close()
            key(Key.DirectionDown)
            assertEquals(1, selections.size)
            key(Key.Enter)
            key(Key.DirectionUp)
            key(Key.Spacebar)
            assertEquals(listOf("novel_tab", "follow_tab", "novel_tab"), selections)
        } finally {
            scene.close()
        }
    }

    @Test fun navigationUsesTheSelectedLocale() = runBlocking(Dispatchers.Swing) {
        val initial = Locale.getDefault()
        try {
            for ((tag, home, novels) in listOf(
                Triple("zh", "首页", "小说"), Triple("en", "Home", "Novels"),
                Triple("zh-TW", "首頁", "小說"), Triple("ja", "ホーム", "小説"),
            )) {
                Locale.setDefault(Locale.forLanguageTag(tag))
                val scene = ImageComposeScene(width = 1280, height = 800, density = Density(1f)) {
                    ProvideTabletFonts {
                        PixivReaderTheme(darkTheme = true) { TabletScaffold("home_tab", {}) { Box(Modifier.fillMaxSize()) } }
                    }
                }
                try {
                    repeat(4) { scene.render().close() }
                    val text = mutableSetOf<String>()
                    fun collect(node: SemanticsNode) {
                        text.addAll(node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text })
                        text.addAll(node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())
                        node.children.forEach(::collect)
                    }
                    scene.semanticsOwners.forEach { collect(it.unmergedRootSemanticsNode) }
                    assertTrue("$tag $text", home in text && novels in text)
                } finally {
                    scene.close()
                }
            }
        } finally {
            Locale.setDefault(initial)
        }
    }

    @Test fun detailCardKeepsItsContentAndFillsNarrowWindows() = runBlocking(Dispatchers.Swing) {
        val width = mutableStateOf(704.dp)
        var bounds = Rect.Zero
        var content: Any? = null
        val scene = ImageComposeScene(704, 400, Density(1f)) {
            PixivReaderTheme(darkTheme = false) {
                Box(Modifier.fillMaxSize()) {
                    ListDetailOverlay("sample", {}, Modifier.width(width.value), listContent = { _, _ -> }) {
                        val instance = remember { Any() }
                        SideEffect { content = instance }
                        Box(Modifier.fillMaxSize().onGloballyPositioned { bounds = it.boundsInRoot() })
                    }
                }
            }
        }
        try {
            val split = Rect(412f, 12f, 692f, 388f)
            repeat(3) { scene.render().close() }
            assertEquals(split, bounds)
            val original = checkNotNull(content)
            for (next in listOf(703, 360, 704)) {
                width.value = next.dp
                repeat(3) { scene.render().close() }
                assertEquals(if (next == 704) split else Rect(0f, 0f, next.toFloat(), 400f), bounds)
                assertSame(original, content)
            }
        } finally {
            scene.close()
        }
    }

    @Test fun renderTabletAndNarrowWindow() = runBlocking(Dispatchers.Swing) {
        for (width in listOf(599, 600, 839, 840, 1280)) {
            val back = BackStack()
            val scene = ImageComposeScene(width = width, height = 800, density = Density(1f)) {
                PixivReaderTheme {
                    CompositionLocalProvider(LocalBackStack provides back) {
                        Surface {
                            TabletScaffold("home_tab", {}) {
                                ListDetailOverlay("sample", {}, listContent = { _, _ ->
                                    Box(Modifier.fillMaxSize(), Alignment.Center) { Text("pixiv") }
                                }) { Text("1280 × 800") }
                            }
                        }
                    }
                }
            }
            try {
                scene.render().use { assertTrue(it.width == width && it.height == 800) }
                assertTrue(back.back())
            } finally {
                scene.close()
            }
        }
    }
}
