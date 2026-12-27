package com.pixiv.reader.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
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
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.PagerTabs
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.mainNavigationItems
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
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

    @Test fun indicatorsFollowPartialPageBeforeSelectionChanges() = runBlocking(Dispatchers.Swing) {
        val labels = listOf(Res.string.me_thumb_quality_medium, Res.string.me_thumb_quality_large)
        val scene = ImageComposeScene(540, 96, Density(1f)) {
            PixivReaderTheme(darkTheme = false) {
                val pager = rememberPagerState(initialPageOffsetFraction = 0.4f) { labels.size }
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
