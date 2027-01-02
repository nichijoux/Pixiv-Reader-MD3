package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.PageBatch
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.app.TabletSceneData
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.model.AuthorCounts
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.core.network.model.PIXIV_MESSAGES_URL
import com.pixiv.reader.core.network.update.AppRelease
import com.pixiv.reader.core.ui.component.auth.AppLockScreen
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.input.UpdatePrompt
import com.pixiv.reader.core.ui.component.input.UpdateReleaseContent
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.feature.comic.ui.ComicReaderLayout
import com.pixiv.reader.feature.comic.ui.ComicReaderPage
import com.pixiv.reader.feature.comic.ui.ComicReaderPager
import com.pixiv.reader.feature.viewer.GifExportSheet
import com.pixiv.reader.feature.viewer.WallpaperConfirmDialog
import com.pixiv.reader.core.network.search.SauceNaoMatch
import com.pixiv.reader.core.network.translate.TranslationSettings
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.feature.onboarding.images.Res as SampleArt
import com.pixiv.reader.feature.onboarding.images.preview_illust_dawn
import com.pixiv.reader.feature.onboarding.images.preview_illust_starlight
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.app.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.me_thumb_quality_large
import com.pixiv.reader.shared.resources.me_thumb_quality_medium
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withTimeout
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalComposeUiApi::class)
class WindowFlowTest {
    @get:Rule val folder = TemporaryFolder()
    private val out = File("build/reports/previews")
    private val translated = mutableListOf<String>()
    private val captionTranslations = mutableListOf<String>()
    private val bookmarkEdits = mutableListOf<Triple<Long, Boolean, List<String>>>()
    private var editingBookmarks = false
    private val watchChanges = mutableListOf<Boolean>()
    private val markers = mutableMapOf<Long, Int>()
    private val wallpaperCalls = mutableListOf<String>()
    private var clipboardReads = 0
    private val missingKey = DownloadKey("illust", 9876, "original")
    private val remoteCover = "https://i.pximg.net/img-master/missing-local.jpg"
    private val localCovers = mutableListOf<DownloadPage>()
    private var remoteCovers = 0
    private val person = Creator(TabletSceneData.AUTHOR_ID, TabletSceneData.AUTHOR)
    private val works = TabletSceneData.entries.map { item ->
        val image = if (item.night) "starlight" else "dawn"
        Work(item.id, Kind.ILLUST, item.title, person, image, TabletSceneData.ART_WIDTH,
            item.height, TabletSceneData.CAPTION, tags = TabletSceneData.tags,
            pages = if (item.pages == 2) listOf(image, "starlight") else listOf(image),
            pageCount = item.pages)
    }

    private fun previewCover(source: DrawableResource, height: Int): ImageBitmap {
        val scene = ImageComposeScene(width = 400, height = height, density = Density(1f)) {
            Image(painterResource(source), null, Modifier.fillMaxSize())
        }
        return try {
            repeat(3) { scene.render().close() }
            scene.render().toComposeImageBitmap()
        } finally {
            scene.close()
        }
    }

    @OptIn(InternalComposeUiApi::class)
    @Test fun qualityPillSeparatesMousePressFromKeyboardFocus() = runBlocking(Dispatchers.Swing) {
        val selected = mutableIntStateOf(0)
        val options = listOf(0 to Res.string.me_thumb_quality_medium, 1 to Res.string.me_thumb_quality_large)
        val scene = ImageComposeScene(640, 48, density = Density(1f), coroutineContext = Dispatchers.Swing) {
            PixivReaderTheme(darkTheme = false) {
                PillSegmentedRow(options, selected.intValue, { selected.intValue = it })
            }
        }
        try {
            var time = System.nanoTime()
            suspend fun pixels() = with(scene) {
                repeat(3) {
                    render(time).close()
                    delay(5)
                    time += 16_000_000L
                }
                render(time).use { it.toComposeImageBitmap().toPixelMap() }
            }
            val before = pixels()
            val target = Offset(480f, 24f)
            scene.sendPointerEvent(PointerEventType.Press, target, type = PointerType.Mouse)
            val down = pixels()
            assertEquals(0, selected.intValue)
            // 避开文字，分别检查目标项的底色和焦点框。
            assertEquals(before[400, 24], down[400, 24])
            assertEquals(before[400, 5], down[400, 5])
            scene.sendPointerEvent(PointerEventType.Release, target, type = PointerType.Mouse)
            pixels()
            time += 500_000_000L
            val after = pixels()
            assertEquals(1, selected.intValue)
            assertNotEquals(before[400, 24], after[400, 24])
            assertEquals(before[80, 24], after[400, 24])
            assertEquals(before[400, 5], after[400, 5])
            scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyDown))
            scene.sendKeyEvent(KeyEvent(Key.Tab, KeyEventType.KeyUp))
            val keyed = pixels()
            assertNotEquals(before[80, 5], keyed[80, 5])
            assertEquals(1, selected.intValue)
        } finally {
            scene.close()
        }
    }

    @Test fun sharedDialogsAndComicRetry() = runBlocking(Dispatchers.Swing) {
        val initial = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val step = mutableIntStateOf(0)
        val back = BackStack()
        val exported = mutableListOf<UgoiraExportFormat>()
        val scene = ImageComposeScene(
            width = TabletSceneData.WIDTH, height = TabletSceneData.HEIGHT, density = Density(1f),
            coroutineContext = Dispatchers.Swing,
        ) {
            ProvideTabletFonts {
                PixivReaderTheme(darkTheme = false) {
                    CompositionLocalProvider(LocalBackStack provides back) {
                        when (step.intValue) {
                            0 -> AppLockScreen(null, 0) { step.intValue = 1 }
                            1 -> GifExportSheet(
                                onDismiss = { step.intValue = 2 },
                                onExport = { exported += it },
                                onOriginal = { error("Wrong format") },
                            )
                            2 -> WallpaperConfirmDialog(onConfirm = { step.intValue = 3 }, onDismiss = {})
                            3 -> UpdateReleaseContent(
                                release = AppRelease("v2", "v2", "本地测试", ""),
                                currentVersion = "v1", history = null, title = "版本更新", dismissText = "稍后",
                                state = UpdatePrompt.Downloading(50, 100, 0.5f),
                                formatSize = { "$it B" }, onCancelDownload = { step.intValue = 4 },
                                onStartDownload = { error("Unexpected download") },
                                onOpenBrowser = { error("Unexpected link") }, onDismiss = {},
                            )
                            else -> ComicReaderLayout(LoadState.Content(7L), onRetry = {}) { episode ->
                                ComicReaderPager(
                                    episodeId = episode, workTitle = "漫画", title = "第一话", pageCount = 1,
                                    nextEpisode = null, onBack = {}, onOpenNext = { error("No next episode") },
                                ) {
                                    ComicReaderPage(
                                        page = if (step.intValue == 4) LoadState.Error() else LoadState.Content("已重试"),
                                        width = 4, height = 2, onRetry = { step.intValue = 5 },
                                    ) { Text(it) }
                                }
                            }
                        }
                    }
                }
            }
        }
        try {
            scene.preview("app-lock")
            scene.click("立即解锁")
            scene.preview("animation-export", frames = 18)
            scene.assertVisible("下载原图")
            scene.click("MP4 视频")
            assertEquals(listOf(UgoiraExportFormat.MP4), exported)
            scene.preview("wallpaper-confirm")
            scene.click("设为壁纸")
            scene.preview("update-prompt")
            scene.assertVisible("正在下载：50 B / 100 B (50%)")
            scene.click("取消下载")
            scene.preview("comic-page-error")
            scene.click("重试")
            scene.preview()
            scene.assertVisible("已重试")
            assertFalse("Dialog still handles back", back.back())
        } finally {
            scene.close()
            Locale.setDefault(initial)
        }
    }

    @Test fun filteredHomeStopsAtFourAndNeverFlashesAnIncompatibleSnapshot() = runBlocking(Dispatchers.Swing) {
        val initial = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val root = folder.root.toPath()
        DesktopConsent(root).accept()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        try {
            val ready = withTimeout(10_000) { session.status.filterIsInstance<DesktopSession.Status.Ready>().first() }
            val db = ready.services.library
            db.finishAppearance("light", "zh")
            db.save(db.preferences.value.copy(hideAdult = true, hideAi = false, seenTours = setOf("main")))
            val auth = object : Accounts by network {
                override val state = MutableStateFlow(SessionState(Identity(91, "fixture"), generation = 1))
            }
            val art = Work(77, Kind.ILLUST, "第五页样例", person, ai = true, width = 600, height = 800)
            val requested = mutableListOf<String?>()
            var offline = false
            val fixtureCatalog = object : Catalog by network.sources.catalog {
                override suspend fun trending() = emptyList<Trend>()
                override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                    if (query.feed != Feed.HOME) return Page(emptyList())
                    requested += cursor
                    if (offline) throw java.io.IOException("offline")
                    return if (cursor == "4") Page(listOf(art))
                    else Page(listOf(art.copy(adult = true)), requested.size.toString())
                }
            }
            val services = with(ready.services) { AppServices(auth, library, fixtureCatalog, downloads, actions, books, artwork, consent) }
            val back = BackStack()
            val scene = ImageComposeScene(width = 1280, height = 800, density = Density(1f), coroutineContext = Dispatchers.Swing) {
                ProvideTabletFonts { ReaderApp(services, back, emptyFlow(), false) {} }
            }
            try {
                withTimeout(10_000) { while (requested.size < 4) scene.preview(frames = 1) }
                scene.preview(frames = 16)
                assertEquals(listOf(null, "1", "2", "3"), requested)
                scene.click("加载更多")
                scene.preview()
                assertEquals("4", requested.last())
                scene.assertVisible(art.title)
                db.save(db.preferences.value.copy(novelDefaultLanguage = NovelLanguageFilter.JAPANESE.value))
                scene.preview(frames = 1)
                scene.assertVisible(art.title)
                db.snapshot(Query(Feed.HOME), Page(listOf(art), "cached"))
                offline = true
                db.save(db.preferences.value.copy(hideAi = true))
                repeat(16) {
                    scene.preview(frames = 1)
                    assertFalse("过滤变更后第 ${it + 1} 帧仍显示旧作品", scene.hasText(art.title))
                }
                assertEquals(listOf(null, "1", "2", "3", "4", null), requested)
                db.save(db.preferences.value.copy(hideAi = false))
                scene.preview()
                scene.assertVisible(art.title)
                assertEquals(listOf(null, "1", "2", "3", "4", null, null), requested)
            } finally {
                scene.close()
            }
        } finally {
            job.cancelAndJoin()
            network.connection.value.close()
            Locale.setDefault(initial)
        }
    }

    private val paneArt = works.take(3).map {
        when (it.id) {
            1L -> it.copy(cover = "medium")
            2L -> it.copy(favorites = 919)
            else -> it
        }
    }
    private val paneNovels = paneArt.map { it.copy(kind = Kind.NOVEL, title = "小说样例 ${it.id}") }
    private val storedReads = mutableListOf<String?>()
    private val formatted = mutableListOf<Int>()

    private fun withDetailPane(
        feed: Feed,
        novels: List<Work> = paneNovels,
        seriesPage: (String?) -> Page<Work> = { Page(emptyList()) },
        bookSource: BookSource? = null,
        width: Int = 1280,
        fetchDetail: suspend (Work) -> Work = { it.copy(title = "详情 ${it.title}") },
        loadImage: (suspend (String) -> ImageBitmap)? = null,
        check: suspend ImageComposeScene.(Library, BackStack) -> Unit,
    ) = runBlocking(Dispatchers.Swing) {
        val initial = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val root = folder.root.toPath()
        DesktopConsent(root).accept()
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        try {
            val host = withTimeout(10_000) { session.status.filterIsInstance<DesktopSession.Status.Ready>().first() }.services
            host.library.finishAppearance("light", "zh")
            host.library.save(host.library.preferences.value.copy(seenTours = setOf("main", "illust", "novel")))
            val auth = object : Accounts by network {
                override val state = MutableStateFlow(SessionState(Identity(91, "fixture"), generation = 1))
            }
            if (feed == Feed.HISTORY || feed == Feed.LATER) {
                for (id in 136L downTo 1L) host.library.remember(
                    works.first().copy(id = id, title = "本地 $id", favorites = 2000 + id.toInt()),
                    later = feed == Feed.LATER,
                )
            }
            val store = object : Library by host.library {
                override suspend fun list(query: Query, cursor: String?): Page<Work> {
                    storedReads += cursor
                    return host.library.list(query, cursor)
                }
            }
            val fixtureCatalog = object : Catalog by host.catalog {
                override val fanbox = FixtureFanboxSource().apply {
                    active = true
                    failOnce = "701"
                }
                override suspend fun trending() = emptyList<Trend>()
                override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean) = emptyList<String>()
                override suspend fun isUserBlocked(id: Long) = false
                override suspend fun marker(novelId: Long): Int? = null
                override suspend fun fetch(query: Query, cursor: String?) = when (query.feed) {
                    Feed.HOME -> Page(paneArt)
                    Feed.NOVELS -> Page(novels)
                    Feed.SERIES -> seriesPage(cursor)
                    else -> Page(emptyList())
                }
                override suspend fun detail(work: Work) = fetchDetail(work)
            }
            // 用各卡片的计数格式化次数检测无关重组，不依赖机器速度。
            val platform = object : PlatformActions by host.actions {
                override suspend fun probe(prefs: Preferences): Nothing {
                    assertEquals("mirror.example", prefs.mirror)
                    error("Offline transport unavailable")
                }
                override fun resolveLink(text: String) = if (text == "pixiv://fixture") Destination.Listing(Query(feed)) else null
                override fun count(value: Int): String {
                    formatted += value
                    return host.actions.count(value)
                }
            }
            val image = ImageBitmap(320, 240)
            val images = object : ArtworkLoader by host.artwork {
                override suspend fun load(url: String) = loadImage?.invoke(url) ?: image
            }
            val services = with(host) { AppServices(auth, store, fixtureCatalog, downloads, platform, bookSource ?: books, images, consent) }
            val back = BackStack()
            val events = if (feed == Feed.HOME) emptyFlow() else flowOf("pixiv://fixture")
            val scene = ImageComposeScene(width, 800, Density(1f), coroutineContext = Dispatchers.Swing) {
                ProvideTabletFonts { ReaderApp(services, back, events, false) {} }
            }
            try {
                scene.check(host.library, back)
            } finally {
                scene.close()
            }
        } finally {
            job.cancelAndJoin()
            network.connection.value.close()
            Locale.setDefault(initial)
        }
    }

    @Test fun networkMirrorSurvivesSaveAndProbeFailure() = withDetailPane(Feed.HOME) { db, _ ->
        preview(frames = 16)
        click("我的")
        preview(frames = 18)
        click("网络")
        preview()
        assertVisible("默认网络（推荐）")
        assertVisible("手动代理")
        fill("mirror.example")
        preview()
        click("保存并应用")
        preview(frames = 18)
        assertEquals("mirror.example", db.preferences.value.mirror)
        assertEquals("system", db.preferences.value.networkForm().proxyMode)
        assertVisible("已保存并立即生效")
        assertVisible("恢复默认设置")
        click("账号与内容")
        preview()
        assertVisible("我的收藏")
        click("网络")
        preview(frames = 16)
        assertVisible("恢复默认设置")
        click("测试连接")
        preview()
        assertVisible("连接失败")
        assertFalse(hasText("配置有误，请检查主机、端口或镜像域名"))
        click("恢复默认设置")
        preview()
        click("保存并应用")
        preview(frames = 18)
        assertEquals("", db.preferences.value.mirror)
        assertFalse(hasText("恢复默认设置"))
    }

    @Test fun settingsCategoryHighlightStaysBetweenItsRestingColors() = withDetailPane(Feed.HOME) { db, _ ->
        preview(frames = 16)
        click("我的")
        preview(frames = 18)
        fun category(label: String): Offset {
            fun find(node: SemanticsNode): SemanticsNode? {
                if (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label }) return node
                return node.children.firstNotNullOfOrNull(::find)
            }
            val text = semanticsOwners.firstNotNullOf { find(it.unmergedRootSemanticsNode) }
            val tab = generateSequence(text) { it.parent }.first { SemanticsProperties.Selected in it.config }
            val bounds = tab.boundsInRoot
            return Offset(bounds.right - 24f, bounds.center.y)
        }
        var time = System.nanoTime()
        suspend fun switch(from: String, to: String, rapid: Boolean = false, dark: Boolean = false) {
            val old = category(from)
            val target = category(to)
            suspend fun sample(): List<Int> {
                time += 16_000_000L
                delay(5)
                return render(time).use { image ->
                    val pixels = image.toComposeImageBitmap().toPixelMap()
                    listOf(old, target).flatMap { point ->
                        val color = pixels[point.x.toInt(), point.y.toInt()]
                        listOf(color.red, color.green, color.blue).map { (it * 255f + 0.5f).toInt() }
                    }
                }
            }
            val before = sample()
            assertEquals("未切换到预期的主题", dark, before.takeLast(3).average() < 128)
            sendPointerEvent(PointerEventType.Move, target, type = PointerType.Mouse)
            sendPointerEvent(PointerEventType.Press, target, type = PointerType.Mouse)
            val frames = MutableList(4) { sample() }
            sendPointerEvent(PointerEventType.Release, target, type = PointerType.Mouse)
            if (rapid) {
                for (point in listOf(target, old, target)) {
                    repeat(3) { frames.add(sample()) }
                    tap(point.x, point.y)
                }
            }
            repeat(28) { frames.add(sample()) }
            val after = frames.last()
            assertNotEquals(before.take(3), before.takeLast(3))
            assertEquals(before.take(3), after.takeLast(3))
            assertEquals(before.takeLast(3), after.take(3))
            assertTrue("应保留底色渐变", frames.any { it != before && it != after })
            // 选中与取消选中都不能在过渡途中出现比两端更暗或更亮的闪帧。
            for ((index, frame) in frames.withIndex()) {
                for (channel in frame.indices) {
                    val range = (minOf(before[channel], after[channel]) - 1)..(maxOf(before[channel], after[channel]) + 1)
                    assertTrue("$from → $to 第 $index 帧 $frame 超出 $before 和 $after", frame[channel] in range)
                }
            }
        }
        switch("账号与内容", "外观与显示")
        switch("外观与显示", "浏览与阅读", rapid = true)
        db.save(db.preferences.value.copy(theme = "dark"))
        repeat(20) {
            time += 32_000_000L
            render(time).close()
            delay(5)
        }
        switch("浏览与阅读", "账号与内容", dark = true)
    }

    @Test fun openingAndSwitchingDetailsOnlyUpdatesTheMatchingCard() = withDetailPane(Feed.HOME) { _, back ->
        for (rows in listOf(paneArt, paneNovels)) {
            val before = formatted.count { it == 919 }
            if (rows === paneNovels) click("小说")
            preview(frames = 18)
            val settled = formatted.count { it == 919 }
            assertTrue(settled > before)
            for (row in listOf(rows.first(), rows.last())) {
                click(row.title)
                preview(frames = 16)
                assertVisible("详情 ${row.title}")
                assertFalse(hasText(row.title))
                assertEquals(settled, formatted.count { it == 919 })
            }
            assertTrue(back.back())
            preview(frames = 16)
            assertVisible("详情 ${rows.first().title}")
            assertVisible(rows[1].title)
            assertEquals(settled, formatted.count { it == 919 })
        }
    }

    @Test fun detailKeepsThePreviewUntilTheFullImageIsReady() {
        val details = CompletableDeferred<Unit>()
        val full = CompletableDeferred<Unit>()
        val loads = mutableListOf<String>()
        val row = paneArt.first()
        val thumbnail = previewCover(SampleArt.drawable.preview_illust_dawn, row.height)
        val original = previewCover(SampleArt.drawable.preview_illust_starlight, row.height)
        withDetailPane(Feed.HOME, fetchDetail = {
            details.await()
            it.copy(title = "详情 ${it.title}", pages = listOf("full", "second"))
        }, loadImage = { url ->
            loads.add(url)
            // 重建预览时让重新解码也经过异步等待，避免内存命中掩盖空白帧。
            if (details.isCompleted && url == row.cover) full.await()
            if (url == "full") {
                full.await()
                original
            } else thumbnail
        }) { _, _ ->
            preview(frames = 16)
            click(row.title)
            preview(frames = 20)
            fun pixel() = render(System.nanoTime()).use { it.toComposeImageBitmap().toPixelMap()[1080, 170] }
            val before = pixel()
            loads.clear()
            details.complete(Unit)
            repeat(12) { frame ->
                preview(frames = 1)
                assertEquals("详情回填第 ${frame + 1} 帧", before, pixel())
            }
            assertVisible("详情 ${row.title}")
            assertEquals("重复加载预览图 $loads", 0, loads.count { it == row.cover })
            assertEquals(1, loads.count { it == "full" })
            full.complete(Unit)
            preview()
            assertNotEquals(before, pixel())
            assertEquals(1, loads.count { it == "full" })
        }
    }

    @Test fun detailKeepsIdenticalCoverAndRetriesOnlyTheFailedPage() {
        val details = CompletableDeferred<Unit>()
        val loads = mutableListOf<String>()
        val row = paneArt.first()
        val image = previewCover(SampleArt.drawable.preview_illust_dawn, row.height)
        withDetailPane(Feed.HOME, fetchDetail = {
            details.await()
            it.copy(pages = listOf(it.pages.first(), "second"))
        }, loadImage = { url ->
            loads.add(url)
            if (url == "second" && loads.count { it == url } == 1) error("模拟第二页首次加载失败")
            image
        }) { db, _ ->
            db.save(db.preferences.value.copy(thumbQuality = ThumbImageQuality.LARGE.value))
            preview(frames = 16)
            loads.clear()
            click(row.title)
            preview(frames = 20)
            assertEquals(listOf(row.pages.first()), loads)
            loads.clear()
            details.complete(Unit)
            preview(frames = 16)
            assertVisible("1 / 2")
            assertFalse(hasText("加载失败，重试"))
            assertEquals(listOf("second"), loads)
            suspend fun swipe(from: Float, to: Float) {
                sendPointerEvent(PointerEventType.Press, Offset(from, 170f), type = PointerType.Touch)
                repeat(8) { step ->
                    val x = from + (to - from) * (step + 1) / 8
                    sendPointerEvent(PointerEventType.Move, Offset(x, 170f), type = PointerType.Touch)
                    preview(frames = 1)
                }
                sendPointerEvent(PointerEventType.Release, Offset(to, 170f), type = PointerType.Touch)
                preview(frames = 20)
            }
            swipe(1230f, 920f)
            assertVisible("2 / 2")
            assertVisible("加载失败，重试")
            assertEquals(listOf("second"), loads)
            click("加载失败，重试")
            preview()
            assertFalse(hasText("加载失败，重试"))
            swipe(920f, 1230f)
            assertVisible("1 / 2")
            assertEquals(listOf("second", "second"), loads)
        }
    }

    private fun withReader(
        text: String,
        check: suspend ImageComposeScene.(Library, BackStack, List<Work>) -> Unit,
    ) {
        val chapters = paneNovels.map { it.copy(seriesId = 9, title = "沿岸故事 · ${it.id}") }
        val books = object : BookSource {
            override suspend fun read(id: Long, source: String, conversion: Int) =
                Book("沿岸故事 · $id", "Sora", MarkdownNovelParser.parse(text), 9)
        }
        withDetailPane(Feed.HOME, chapters, { Page(chapters) }, books, width = 980) { db, back ->
            db.save(db.preferences.value.copy(seenTours = setOf("main", "novel", "reader")))
            preview(frames = 16)
            click("小说")
            preview(frames = 16)
            click(chapters.first().title)
            preview(frames = 16)
            click("开始阅读")
            preview(frames = 25)
            tap(490f, 400f)
            preview(frames = 16)
            check(db, back, chapters)
        }
    }

    @OptIn(InternalComposeUiApi::class)
    @Test fun readerTocOverlaysBothPagesWithoutMovingTheText() {
        val text = (1..160).joinToString("\n\n") { "海风掠过灯塔，远处的船缓缓驶入港口。第 $it 段" }
        withReader(text) { db, back, chapters ->
            fun paper() = buildList {
                fun visit(node: SemanticsNode) {
                    val bounds = node.boundsInRoot
                    node.config.getOrNull(SemanticsProperties.Text).orEmpty().forEach {
                        if (bounds.height > 0 && ("海风" in it.text || (" / " in it.text && bounds.top > 760f))) {
                            add(it.text to bounds)
                        }
                    }
                    node.children.forEach(::visit)
                }
                semanticsOwners.forEach { visit(it.unmergedRootSemanticsNode) }
            }
            fun press(key: Key) {
                sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
                sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
            }
            for (mode in ReaderPageMode.entries) {
                val style = if (mode == ReaderPageMode.PAGINATE) BottomNavBarStyle.FLOATING_CAPSULE else BottomNavBarStyle.DOCKED
                db.save(db.preferences.value.copy(readerMode = mode.value, bottomNavBarStyle = style.value))
                preview(frames = 20)
                val before = paper()
                assertTrue(before.any { "海风" in it.first && it.second.left < 490f })
                assertEquals(mode != ReaderPageMode.SCROLL, before.any { "海风" in it.first && it.second.left > 490f })
                assertTrue(before.any { " / " in it.first })
                click("目录")
                preview("reader-toc-${mode.name.lowercase()}", 20)
                assertVisible(chapters[1].title)
                assertVisible("设置")
                assertVisible("搜索")
                assertEquals(before, paper())
                press(Key.PageDown)
                preview()
                when (mode) {
                    ReaderPageMode.SCROLL -> press(Key.Escape)
                    ReaderPageMode.PAGINATE -> tap(900f, 420f)
                    ReaderPageMode.SIMULATION -> assertTrue(back.back())
                }
                preview(frames = 18)
                assertFalse(hasText(chapters[1].title))
                assertEquals(before, paper())
            }
            click("目录")
            preview(frames = 16)
            click(chapters[1].title)
            preview(frames = 24)
            assertVisible(chapters[1].title)
            assertFalse(hasText(chapters[2].title))
            assertTrue(back.back())
        }
    }

    @Test fun readerToolbarPanelsShareRoundedShadowsAboveBothBarStyles() {
        withReader("海风掠过灯塔。") { db, _, chapters ->
            for (style in BottomNavBarStyle.entries) {
                db.save(db.preferences.value.copy(bottomNavBarStyle = style.value))
                preview(frames = 16)
                val floating = style == BottomNavBarStyle.FLOATING_CAPSULE
                val left = if (floating) 280 else 126
                val bottom = if (floating) 718 else 730
                val progress = if (floating) "展开进度跳转" else "进度"
                for ((label, expected) in listOf(
                    "目录" to chapters[1].title, "搜索" to "输入关键词搜索正文",
                    "设置" to "阅读设置", progress to "进度",
                )) {
                    click(label)
                    preview("reader-${style.name.lowercase()}-$label", 20)
                    assertVisible(expected)
                    assertEquals(label == "目录", hasText(chapters[1].title))
                    assertEquals(label == "搜索", hasText("输入关键词搜索正文"))
                    assertEquals(label == "设置", hasText("阅读设置"))
                    render(System.nanoTime()).use { image ->
                        val pixels = image.toComposeImageBitmap().toPixelMap()
                        // 短正文在面板后留出纯色纸面。两侧和底部应有渐淡的投影，角外比直边更浅。
                        for (x in listOf(left, image.width - left - 1)) {
                            val out = if (x == left) -1 else 1
                            val edge = pixels[x + out * 2, bottom - 36].red
                            val paper = pixels[x + out * 14, bottom - 36].red
                            assertTrue("$style $label 侧边投影 x=$x", edge < paper)
                            assertTrue("$style $label 圆角 x=$x", pixels[x + out * 2, bottom - 2].red > edge)
                            assertTrue("$style $label 底部投影 x=$x", pixels[x - out * 36, bottom + 1].red < paper)
                        }
                    }
                }
                click("目录")
                preview(frames = 18)
                assertVisible(chapters[1].title)
                click("目录")
                preview(frames = 18)
                assertFalse(hasText(chapters[1].title))
            }
        }
    }

    @Test fun novelDetailOnlyOffersSeriesForPositiveIdsEvenWithoutChapters() {
        val books = listOf(0L, 9L, -1L, null).mapIndexed { index, seriesId ->
            paneNovels.first().copy(id = 51L + index, title = "小说 ${index + 1}", seriesId = seriesId)
        }
        withDetailPane(Feed.HOME, books) { _, _ ->
            preview(frames = 18)
            click("小说")
            preview(frames = 18)
            for ((index, book) in books.withIndex()) {
                if (!hasText(book.title)) scrollTo(index)
                click(book.title)
                preview(frames = 16)
                assertVisible("详情 ${book.title}")
                assertVisible("开始阅读")
                assertFalse(hasText("系列目录"))
                assertEquals("系列 ID ${book.seriesId}", book.seriesId == 9L, hasText("查看系列"))
            }
        }
    }

    @Test fun novelPaneShowsLaterChaptersAfterAHiddenFirstPage() {
        val book = paneNovels.first().copy(id = 29769347L, seriesId = 12795527L, title = "旅途终章")
        val requests = mutableListOf<String?>()
        withDetailPane(Feed.HOME, listOf(book), seriesPage = { cursor ->
            requests += cursor
            when (cursor) {
                null -> Page(listOf(book.copy(id = 1, title = "不可见章节", muted = true)), "30")
                "30" -> Page(listOf(book.copy(id = 24027688L, title = "海边的车站")), "60")
                "60" -> Page(listOf(book.copy(id = 24941253L, title = "夜航")), "90")
                "90" -> {
                    if (requests.count { it == "90" } == 2) error("续页暂时不可用")
                    Page(listOf(book.copy(title = "旅途终章 · 正文")))
                }
                else -> error("错误游标")
            }
        }) { _, _ ->
            preview(frames = 18)
            click("小说")
            preview(frames = 18)
            click(book.title)
            preview(frames = 18)
            assertEquals(listOf(null, "30", "60", "90"), requests)
            scrollTo(2, minX = 800f)
            preview("novel-series-late-chapter")
            assertVisible("系列目录")
            assertVisible("旅途终章 · 正文")
            assertVisible("当前")
            assertVisible("查看系列")
            assertFalse(hasText("不可见章节"))
            click("夜航")
            preview(frames = 18)
            assertVisible("详情 夜航")
            assertEquals(listOf(null, "30", "60"), requests.drop(4))
            scrollTo(2, minX = 800f)
            click("加载更多", minX = 800f)
            preview()
            assertVisible("夜航")
            click("加载更多失败 · 点击重试", minX = 800f)
            preview()
            assertVisible("旅途终章 · 正文")
            assertEquals(listOf("90", "90"), requests.drop(7))
        }
    }

    @Test fun fanboxSwitchesArticlesWithoutRebuildingPosts() = withDetailPane(Feed.FANBOX) { _, back ->
        preview(frames = 18)
        val posts = formatted.count { it == 19 }
        assertTrue(posts > 0)
        click("小镇散步")
        preview(frames = 16)
        assertVisible("重试")
        assertEquals(posts, formatted.count { it == 19 })
        click("小镇散步")
        preview(frames = 16)
        assertVisible("春日的小镇，美好而安静。")
        assertEquals(posts, formatted.count { it == 19 })
        click("夏日画集")
        preview()
        assertVisible("需赞助解锁")
        assertEquals(posts, formatted.count { it == 19 })
        assertTrue(back.back())
        preview(frames = 16)
        assertFalse(hasText("需赞助解锁"))
        assertEquals(posts, formatted.count { it == 19 })
    }

    @Test fun historyVisitKeepsLoadedPagesAndStillMovesRecordToTop() = checkStoredPane(Feed.HISTORY)
    @Test fun readLaterVisitKeepsPaneUntilActualRemoval() = checkStoredPane(Feed.LATER)

    private suspend fun ImageComposeScene.scrollTo(index: Int, minX: Float = Float.NEGATIVE_INFINITY) {
        fun scroll(node: SemanticsNode): Boolean {
            if (node.boundsInRoot.left >= minX && node.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange) != null &&
                node.config.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(index) == true) return true
            return node.children.any(::scroll)
        }
        assertTrue(semanticsOwners.any { scroll(it.unmergedRootSemanticsNode) })
        preview(frames = 14)
    }

    private fun checkStoredPane(feed: Feed) = withDetailPane(feed) { db, _ ->
        preview(frames = 18)
        scrollTo(35)
        scrollTo(47)
        assertVisible("本地 49")
        assertEquals(listOf(null, "40"), storedReads)
        val neighbors = formatted.count { it == 2049 }
        assertTrue(neighbors > 0)
        click("本地 50")
        preview(frames = 20)
        assertEquals(50L, db.list(Query(Feed.HISTORY), null).items.first().id)
        assertVisible("1 / 2")
        assertVisible("详情 本地 50")
        assertVisible("本地 49")
        assertEquals(neighbors, formatted.count { it == 2049 })
        assertEquals(listOf(null, "40"), storedReads)
        if (feed == Feed.LATER) {
            val target = works.first().copy(id = 50)
            db.changeLater(works.first(), false)
            preview(frames = 16)
            assertTrue(db.isLater(target))
            assertVisible("1 / 2")
            db.changeLater(target, false)
            withTimeout(5_000) {
                while (hasText("1 / 2")) preview(frames = 1)
            }
            assertFalse(db.isLater(target))
            assertFalse(hasText("1 / 2"))
        } else {
            scrollTo(76)
            assertEquals(listOf(null, "40", "80"), storedReads)
            scrollTo(89)
            assertVisible("本地 91")
            // 尚未加载的作品从后页移到首位时，继续沿用旧游标会漏掉它。
            db.remember(works.first().copy(id = 130, title = "后页置顶"))
            preview(frames = 16)
            assertTrue(storedReads.drop(3).contains(null))
            scrollTo(0)
            assertVisible("后页置顶")
            assertVisible("1 / 2")
        }
    }

    @Test fun commentDraftSurvivesNetworkEditsButNotAnotherLogin() = runBlocking(Dispatchers.Swing) {
        val initial = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val root = folder.root.toPath()
        DesktopConsent(root).accept()
        DesktopLibrary(root, 0).use {
            it.finishAppearance("light", "zh")
            it.save(it.preferences.value.copy(seenTours = setOf("main", "novel")))
        }
        val network = DesktopNetwork(root) { error("Unexpected browser") }
        val auth = object : Accounts by network {
            override val state = MutableStateFlow(SessionState(Identity(123, "A"), generation = 1))
        }
        val session = DesktopSession(root, network, null)
        val job = launch { session.run() }
        val back = BackStack()
        val events = Channel<String>(4)
        val input = events.receiveAsFlow()
        val offline = object : Catalog by network.sources.catalog {
            override suspend fun fetch(query: Query, cursor: String?) = Page<Work>(emptyList())
            override suspend fun trending() = emptyList<Trend>()
            override suspend fun detail(work: Work) = work.copy(title = "测试小说", creator = person)
            override suspend fun comments(work: Work, cursor: String?, parentId: Long?) = Page<Comment>(emptyList())
            override suspend fun stickers() = emptyList<Sticker>()
            override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) =
                error("Unexpected comment submission")
        }
        val scene = ImageComposeScene(width = 1280, height = 800, density = Density(1f),
            coroutineContext = Dispatchers.Swing) {
            val ready = session.status.collectAsState().value as? DesktopSession.Status.Ready
            if (ready != null) {
                val services = remember(ready) {
                    with(ready.services) { AppServices(auth, library, offline, downloads, actions, books, artwork, consent) }
                }
                ProvideTabletFonts { ReaderApp(services, back, input, false) {} }
            }
        }
        try {
            val ready = withTimeout(10_000) { session.status.filterIsInstance<DesktopSession.Status.Ready>().first() }
            suspend fun openEditor() {
                scene.preview()
                events.send("pixiv://novel/3")
                scene.preview(frames = 16)
                scene.click("评论")
                scene.preview(frames = 16)
            }
            fun assertDraft(expected: String) {
                fun contains(node: SemanticsNode): Boolean =
                    node.config.getOrNull(SemanticsProperties.EditableText)?.text == expected || node.children.any(::contains)
                assertTrue("Missing draft: $expected", scene.semanticsOwners.any { contains(it.unmergedRootSemanticsNode) })
            }
            openEditor()
            scene.fill("保留草稿")
            scene.preview()
            assertDraft("保留草稿")
            val db = ready.services.library
            for (mirror in listOf("a.example.org", "b.example.org")) {
                val old = network.connection.value
                db.save(db.preferences.value.copy(mirror = mirror, proxyHost = "localhost", proxyPort = 8080))
                val next = withTimeout(5_000) { network.connection.first { it !== old } }
                auth.state.value = auth.state.value.copy(connectionVersion = next.version)
                scene.preview()
                assertDraft("保留草稿")
            }
            assertTrue(back.back())
            scene.preview()
            scene.click("评论")
            scene.preview()
            assertDraft("保留草稿")
            auth.state.value = SessionState(Identity(456, "B"), generation = 2)
            openEditor()
            assertDraft("")
            scene.fill("乙的草稿")
            scene.preview()
            auth.state.value = SessionState(Identity(456, "B"), generation = 3)
            openEditor()
            assertDraft("")
        } finally {
            scene.close()
            events.close()
            job.cancelAndJoin()
            network.connection.value.close()
            Locale.setDefault(initial)
        }
    }

    @Test fun tabletFlowAndBackOrder() = runBlocking(Dispatchers.Swing) {
        val initial = Locale.getDefault()
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val root = folder.root.toPath()
        val network = DesktopNetwork(root) { error("Network disabled") }
        val connection = network.connection.value
        val db = DesktopLibrary(root, 123)
        val auth = object : Accounts by network {
            override val state = MutableStateFlow(SessionState())
        }
        val fanboxSite = FixtureFanboxSource()
        val catalog = object : Catalog by connection.catalog {
            override val fanbox = fanboxSite
            override val translations = object : Translations by connection.catalog.translations {
                override suspend fun translate(text: String, language: String, approved: TranslationSettings?): String {
                    if (text == TabletSceneData.CAPTION) {
                        captionTranslations += text
                        check(approved == settings.value)
                        return "A windy night"
                    }
                    check(approved != null)
                    translated += text
                    return "第 ${translated.size} 段样例译文"
                }
                override suspend fun test(settings: TranslationSettings, text: String) = error("No external service")
                override suspend fun listModels(endpoint: String, key: String) = error("No external service")
            }
            override val comics = FixtureComicSource
            override suspend fun fillSeries(
                target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
                ids: List<Long>,
                novels: Boolean,
            ) {
                target.value = ids.associateWith { SeriesDetailInfo("fixture", "共赴夏日旅途", false, 4800) }
            }
            override suspend fun findSources(image: SearchImage, key: String) = SourceResults(
                listOf(SauceNaoMatch(98.2, null, "Pixiv", "星空与海", person.name, 1L, person.id, emptyList())), 35)
            override suspend fun articles(cursor: String?) = PageBatch(
                listOf(ArticlePreview(81, "星空特辑", "fixture", "插画", "2026-08-06", null)), null,
            )
            override suspend fun watchlist(novels: Boolean, cursor: String?) = PageBatch(
                listOf(if (novels) Work(9, Kind.SERIES, "沿岸故事", person, novelSeries = true)
                    else Work(11, Kind.SERIES, "夏日旅途", person, pageCount = 8, latestId = 4L)),
                null,
            )
            override suspend fun notifications(group: Long?, cursor: String?): PageBatch<InboxItem> {
                val item = InboxItem(33, "Hana 关注了你", "fixture", "fixture", "2026-08-03T09:30:00+09:00",
                    false, "pixiv://users/125")
                val list = if (group == null) {
                    List(30) { item.copy(id = it + 100L, text = "通知 $it") } +
                        listOf(item.copy(id = 30, groupTitle = "最近的关注", groupUnread = true), item)
                } else {
                    check(group == 30L)
                    listOf(item, item.copy(id = 34L, text = "已失效", target = "pixiv://users/0"))
                }
                return PageBatch(list, null)
            }
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> = when (query.feed) {
                Feed.NOVELS, Feed.SERIES, Feed.SEARCH_NOVELS, Feed.USER_NOVELS -> Page(works.map { it.copy(kind = Kind.NOVEL, title = "海边的灯塔 · ${it.id}",
                    wordCount = 1200, seriesId = 9, seriesTitle = "沿岸故事") },
                    series = if (query.feed == Feed.SERIES) Work(9, Kind.SERIES, "沿岸故事", person,
                        novelSeries = true, pageCount = works.size, wordCount = works.size * 1200,
                        caption = "灯塔、潮汐与沿海小镇。") else null)
                Feed.BOOKMARKS -> Page(works.map { it.copy(bookmarked = true) })
                Feed.MANGA_SERIES -> Page(works, series = Work(query.id, Kind.SERIES, "夏日旅途", person,
                    pageCount = 8, captionHtml = "看见 <b>灯塔</b>，遇到夏天。"))
                Feed.USER_NOVEL_SERIES -> Page(listOf(Work(9, Kind.SERIES, "沿岸故事", person,
                    novelSeries = true, pageCount = 36, cover = "fixture")))
                Feed.USER_MANGA_SERIES -> Page(listOf(Work(11, Kind.SERIES, "夏日旅途", person, pageCount = 8)))
                Feed.RELATED_USERS -> Page(listOf(Work(125, Kind.USER, "Hana", Creator(125, "Hana"), "fixture")))
                Feed.FOLLOWING_USERS -> Page(listOf(Work(person.id, Kind.USER, person.name, person, "fixture")))
                else -> Page(works)
            }
            override val premium = false
            override suspend fun trending() = TabletSceneData.topics.map { Trend(it, it) }
            override suspend fun suggestions(word: String) = listOf("星空", "星轨")
            override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean) =
                if (privateOnly) listOf("夜读", "笔记") else listOf("星空", "风景")
            override suspend fun bookmarkDetails(work: Work) = BookmarkDetails(false, listOf("星空"))
            override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
                assertTrue("Unexpected bookmark write", editingBookmarks && value)
                bookmarkEdits += Triple(work.id, privateOnly, tags)
                if (work.id == 2L && bookmarkEdits.count { it.first == 2L } == 1) error("offline")
            }
            override suspend fun searchOptions() = SearchOptions(tools = listOf("鉛筆"))
            override suspend fun marker(novelId: Long) = markers[novelId]
            override suspend fun mark(novelId: Long, page: Int?) {
                if (page == null) markers.remove(novelId) else markers[novelId] = page
            }
            override suspend fun stickers() = listOf(Sticker(25L, "fixture"))
            override suspend fun mutedHistory() = MutedHistory(tags = listOf("剪纸"))
            override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean) {
                check(!novel && seriesId == 11L)
                watchChanges += add
            }
            override suspend fun isUserBlocked(id: Long) = false
            override suspend fun changeUserBlock(id: Long, blocked: Boolean) = error("Unexpected block request")
            override suspend fun detail(work: Work) = if (work.kind == Kind.USER) {
                val name = if (work.id == person.id) person.name else "Hana"
                work.copy(title = name, creator = Creator(work.id, name, "fixture"),
                    authorInfo = AuthorInfo(work.id, name, name.lowercase(), "fixture",
                    "画画，也写故事。", AuthorCounts(36, 12, 3, 64, 50)))
            } else if (work.isImage && work.id == works.first().id && work.title.isBlank()) {
                // 操作栏用例需要尚未追更的系列，11 已在作者页追更并在列表撤销了移除。
                works.first().copy(seriesId = 12, seriesTitle = "夏日海岸", favorites = 126, views = 5480)
            } else if (work.isNovel && work.title.isBlank())
                fetch(Query(Feed.SERIES), null).items.first { it.id == work.id }.copy(
                    caption = "潮水在傍晚退去，灯塔在远处亮起。\n\n" + "海岸线一直延伸到山脚。".repeat(45),
                    date = "2026-08-04", favorites = 7688, views = 124000, wordCount = 24000,
                ) else work
            override suspend fun comments(work: Work, cursor: String?, parentId: Long?) =
                if (parentId == null) Page(listOf(Comment(77, person, "晚安。", "2026-08-05", true, null)))
                else Page((1L..4L).map { Comment(80 + it, person, "回信 $it", "2026-08-06", false, null) })
            override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) =
                error("Unexpected comment submission")
        }
        val removals = mutableListOf<Pair<Download, Boolean>>()
        val downloads = object : Downloads {
            override val entries = MutableStateFlow(emptyList<Download>())
            override val batches = MutableStateFlow(emptyList<BatchProgress>())
            override suspend fun startBatch(
                user: AuthorInfo,
                options: UserBatchOptions,
            ) = error("Unexpected batch")
            override suspend fun cancelBatch(id: Long) = error("Unexpected batch")
            override suspend fun retryBatch(id: Long) = error("Unexpected batch")
            override suspend fun dismissBatch(id: Long) = error("Unexpected batch")
            override suspend fun enqueue(work: Work, format: String, scope: String) = error("Unexpected download")
            override suspend fun enqueueSeries(work: Work, format: String, chapters: List<Chapter>, complete: Boolean) =
                error("Unexpected series download")
            override suspend fun retry(key: DownloadKey, expected: Download?) = error("Unexpected download")
            override suspend fun cancel(key: DownloadKey, expected: Download?) = error("Unexpected download")
            override suspend fun forget(key: DownloadKey, expected: Download?, deleteFiles: Boolean): DownloadFileReview? {
                assertEquals(key, expected?.key)
                val row = requireNotNull(expected)
                if (deleteFiles && key.type == "novel") {
                    return DownloadFileReview(row.files) { removals.add(row to true) }
                }
                removals.add(row to deleteFiles)
                return null
            }
        }
        val localBook = folder.newFile("local-reader.txt").apply {
            writeText((0..300).joinToString("\n") { "行" + it.toString().padStart(3, '0') })
        }.toPath().toRealPath().toString()
        val books = object : BookSource {
            override suspend fun read(id: Long, source: String, conversion: Int): Book {
                if (source.isNotEmpty()) return connection.books.read(id, source, conversion)
                val lines = "白色的灯塔站在海边。远处的船缓慢驶向港口。\n\n".repeat(65)
                return Book("海边的灯塔 · $id", "Sora", MarkdownNovelParser.parse("# 第一章\n\n$lines# 第二章\n\n$lines"), 9)
            }
        }
        val icon = renderIcon(384).toComposeImageBitmap()
        val dawn = previewCover(SampleArt.drawable.preview_illust_dawn, 280)
        val starlight = previewCover(SampleArt.drawable.preview_illust_starlight, 340)
        val images = object : ArtworkLoader {
            override val canSetWallpaper = true
            override suspend fun setWallpaper(url: String, valid: suspend () -> Boolean): Boolean {
                if (!valid()) return false
                wallpaperCalls += url
                return true
            }
            override suspend fun fromBytes(bytes: ByteArray) = icon
            override suspend fun load(url: String) = when (url) {
                remoteCover -> icon.also { remoteCovers++ }
                "dawn" -> dawn
                "starlight" -> starlight
                else -> icon
            }
            override suspend fun load(page: DownloadPage) = icon.also {
                if (page.key == missingKey) localCovers += page
            }
            override suspend fun animation(info: AnimationInfo) = error("Unexpected animation")
        }
        val back = BackStack()
        val events = Channel<String>(16)
        val flow = events.receiveAsFlow()
        val externalLinks = mutableListOf<String>()
        val savedLinks = mutableListOf<String>()
        val actions = object : PlatformActions by HostActions(db, null) {
            override suspend fun exportLinks(text: String): Boolean {
                savedLinks += text
                return true
            }
            override fun openLink(url: String) {
                externalLinks += url
                if (url == PIXIV_MESSAGES_URL) throw SecurityException("无浏览器权限")
            }
            override val defaultOutput = "Pictures/PixivReader"
            override suspend fun chooseDocument() = Destination.Reader(0L, localBook, "local-reader")
            override fun portraitDisplay() = false
            override suspend fun clipboardLink(): com.pixiv.reader.core.common.parse.PixivLink? {
                clipboardReads++
                return parseLink("https://www.pixiv.net/novel/show.php?id=3")
            }
            override suspend fun chooseImage(): SearchImage {
                val preview = java.awt.image.BufferedImage(120, 80, java.awt.image.BufferedImage.TYPE_INT_RGB)
                val bytes = java.io.ByteArrayOutputStream()
                javax.imageio.ImageIO.write(preview, "jpg", bytes)
                return SearchImage("test.jpg", bytes.toByteArray())
            }
        }
        var declined = false
        val consent = DesktopConsent(root)
        val saveGate = CompletableDeferred<Unit>()
        val failingOnce = object : FirstRunConsent by consent {
            var first = true
            override suspend fun accept() {
                if (!first) consent.accept() else {
                    first = false
                    saveGate.await()
                    throw java.io.IOException("fixture")
                }
            }
        }
        val services = AppServices(auth, db, catalog, downloads, actions, books, images, failingOnce)
        Locale.setDefault(Locale.US)
        try {
            val compare = ImageComposeScene(width = TabletSceneData.WIDTH, height = TabletSceneData.HEIGHT, density = Density(1f),
                coroutineContext = Dispatchers.Swing) {
                ProvideTabletFonts { ReaderApp(services, back, flow, false) { declined = true } }
            }
            try {
                compare.preview("disclaimer-en")
                compare.assertVisible("Disclaimer & Terms of Use")
                compare.assertVisible("Agree and continue")
            } finally {
                compare.close()
            }
        } finally {
            Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        }
        val windowWidth = mutableIntStateOf(1280)
        val scene = ImageComposeScene(width = TabletSceneData.WIDTH, height = TabletSceneData.HEIGHT, density = Density(1f),
                coroutineContext = Dispatchers.Swing) {
            ProvideTabletFonts {
                Box { Box(Modifier.width(windowWidth.intValue.dp)) { ReaderApp(services, back, flow, false) { declined = true } } }
            }
        }
        try {
            scene.preview("disclaimer")
            scene.assertVisible("免责声明与使用须知")
            assertFalse(consent.accepted.value)
            assertTrue(back.back())
            assertTrue(declined)
            assertFalse(DesktopConsent(root).accepted.value)
            assertEquals(ToggleableState.Off, scene.clickableCheckbox().config.getOrNull(SemanticsProperties.ToggleableState))
            scene.click("我已阅读并了解上述内容及相关风险")
            scene.preview()
            assertEquals(ToggleableState.On, scene.clickableCheckbox().config.getOrNull(SemanticsProperties.ToggleableState))
            scene.click("同意并继续")
            scene.preview()
            assertFalse(failingOnce.first)
            declined = false
            assertTrue(back.back())
            assertFalse(declined)
            saveGate.complete(Unit)
            scene.preview()
            assertFalse(consent.accepted.value)
            scene.assertVisible("保存确认状态失败，请重试")
            scene.click("同意并继续")
            checkFirstAppearance(scene, db)
            scene.preview("login-memory")
            scene.assertVisible("系统凭据库不可用，退出应用后需重新登录。")
            auth.state.value = SessionState(persistent = true)
            scene.preview("login")
            scene.click("网络设置")
            scene.preview("login-network")
            scene.assertVisible("粘贴登录回调链接")
            scene.assertVisible("允许浏览器返回应用")
            scene.assertVisible("离线使用")
            assertTrue(back.back())
            scene.preview()
            events.send("pixiv://account/login?code=")
            scene.preview()
            scene.assertVisible("没有收到有效的授权码。请重新登录，并允许浏览器返回应用。")
            events.send("pixiv://account/login?code=fixture")
            scene.preview()
            scene.assertVisible("本次登录已过期、已处理或尚未发起。请在此窗口重新登录。")
            assertTrue(DesktopConsent(root).accepted.value)
            auth.state.value = SessionState(Identity(person.id, person.name, "fixture"), generation = 1, persistent = true)
            val series = catalog.fetch(Query(Feed.NOVELS)).items.first().copy(id = 9)
            downloads.entries.value = listOf(
                Download(DownloadKey("series", 9, "epub"), series, db.owner, "running", .4f),
                Download(DownloadKey("series", 9, "txt"), series, db.owner, "failed", .2f),
            )
            checkHomeAndReading(scene, back, db, events, externalLinks)
            downloads.entries.value = emptyList()
            scene.click("关注")
            scene.preview("following")
            scene.click("我的")
            scene.preview("profile")
            checkProfileSettings(scene, back, db) { windowWidth.intValue = it }
            db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
            scene.preview()
            checkAuthor(scene, back)
            checkWatchlistAndBlocked(scene, back, db)
            checkComicAndMagazine(scene, back, externalLinks)
            checkFanbox(scene, back, fanboxSite)
            checkPersonalLibrary(scene, back, db)
            val localKey = DownloadKey("illust", 1, "original")
            downloads.entries.value = listOf(
                Download(localKey, works.first(), 123, "done", 1f, listOf("1.jpg", "2.jpg")),
                Download(DownloadKey("novel", 3, "txt"), catalog.fetch(Query(Feed.NOVELS)).items[2],
                    123, "done", 1f, listOf(localBook)),
            )
            downloads.batches.value = listOf(BatchProgress(1L, person.id, person.name, person.avatar,
                true, BatchStage.RUNNING, discoveredCount = 20, completedCount = 9))
            scene.click("下载管理")
            scene.preview("downloads-batch")
            scene.assertVisible("下载中")
            downloads.batches.value = emptyList()
            scene.preview("downloads")
            checkDownloadRemoval(scene, downloads.entries, removals)
            checkDownloadCoversAndLinks(scene, downloads.entries, savedLinks)
            checkLocalReading(scene, back, db, events, downloads.entries.value.last())
            scene.click("作品")
            scene.preview(frames = 18)
            scene.click("星空与海 · 1")
            scene.preview("offline-viewer")
            scene.assertBottomActions("在线详情")
            scene.assertVisible("1/2")
            scene.click("更多")
            scene.preview()
            scene.assertVisible("1 / 2")
            scene.click("下一页")
            scene.preview(frames = 24)
            scene.assertVisible("2/2")
            scene.click("更多")
            scene.preview()
            scene.assertVisible("2 / 2")
            scene.click("放大")
            scene.preview()
            scene.assertVisible("125%")
            assertTrue(back.back())
            scene.preview()
            assertEquals(1, db.position(1, localKey.imageSource))
            scene.click("星空与海 · 1")
            scene.preview("offline-resume")
            scene.assertVisible("2/2")
            scene.click("更多")
            scene.preview()
            scene.assertVisible("2 / 2")
            assertTrue(back.back())
            scene.preview()
            assertTrue(back.back())
            scene.preview()
            assertTrue(back.back())
            scene.preview()
            db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.DOCKED.value))
            events.send("settings")
            scene.preview("settings")
            scene.assertVisible("主题与色彩")
            checkAppearance(scene, back, db)
            scene.click("2 列")
            scene.preview()
            assertEquals(2, db.preferences.value.effectivePortraitColumns)
            assertEquals(0, db.preferences.value.columns)
            scene.click("5 列")
            scene.preview()
            assertEquals(2, db.preferences.value.effectivePortraitColumns)
            assertEquals(5, db.preferences.value.columns)
            scene.click("翻译设置")
            scene.preview("translations", 16)
            scene.click("自定义 LLM")
            scene.preview("translations-llm", 18)
            scene.assertVisible("模型名称")
            scene.click("Google 翻译")
            scene.preview()
            scene.click("浏览与阅读")
            scene.preview("browse-preferences", 16)
            scene.assertVisible("竖向翻页")
            checkDesktopOptions(scene, back, db)
            checkStorage(scene, back, db)
            scene.click("关于与更新")
            scene.preview("about", 16)
            scene.assertVisible("重看功能导览")
            scene.click("更新日志")
            scene.preview("changelog", 24)
            scene.assertVisible("选择升级前的版本")
            assertTrue(back.back())
            scene.preview()
            scene.assertVisible("重看功能导览")
            scene.click("过滤与隐私")
            scene.preview("privacy", 18)
            scene.assertVisible("内容过滤")
            windowWidth.intValue = 520
            scene.preview("settings-narrow")
            scene.assertVisible("内容过滤")
            windowWidth.intValue = 1280
            scene.preview()
            scene.click("网络")
            scene.preview("network", 18)
            scene.assertVisible("图片加载加速（可选）")
            scene.click("手动代理")
            scene.preview("network-proxy", 18)
            scene.assertVisible("代理地址")
            assertTrue(back.back())
            scene.preview("network-discard")
            scene.assertVisible("放弃未保存更改？")
            scene.click("放弃修改")
            scene.preview()
            events.send("search")
            scene.preview("search")
            scene.click("年代榜")
            scene.preview("era-ranking")
            scene.click("2015")
            scene.preview("era-selected")
            scene.assertVisible("2015-12-31")
            scene.click("周榜")
            scene.preview(frames = 18)
            scene.assertVisible("2015-12-31")
            assertTrue(back.back())
            scene.preview()
            scene.click("筛选")
            scene.preview("search-filter")
            scene.assertVisible("重置")
            scene.click("应用筛选")
            scene.preview()
            scene.click("星空")
            scene.preview("search-results")
            scene.assertVisible("非会员热门排序仅预览前 10 项")
            scene.click("保存为常用搜索")
            scene.preview()
            assertEquals("星空", db.savedSearches().single().text)
            scene.click("按最新查看全部")
            scene.preview("search-latest")
            scene.click("小说", minX = 200f)
            scene.preview("search-novels", frames = 18)
            scene.assertVisible("插画")
            scene.click("插画")
            scene.preview(frames = 18)
            scene.click("多选批量下载")
            scene.preview()
            scene.click("星空与海 · 1")
            scene.preview()
            scene.assertVisible("已选 1 项")
            scene.click("全选")
            scene.preview("batch-selection")
            scene.assertVisible("已选 36 项")
            windowWidth.intValue = 440
            scene.preview("batch-narrow")
            scene.assertVisible("已选 36 项")
            scene.click("清空")
            scene.preview()
            scene.assertVisible("已选 0 项")
            assertTrue(back.back())
            windowWidth.intValue = 1280
            scene.preview()
            scene.click("清除")
            scene.preview("search-saved")
            scene.assertVisible("星空")
            scene.click("以图搜图")
            scene.preview()
            scene.click("从相册选图")
            scene.preview()
            scene.click("上传并搜索")
            scene.preview("reverse-search")
            scene.click("打开插画 #1")
            scene.preview("illust-wide", 16)
            db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
            scene.preview("illust-wide-actions", 16)
            scene.assertVisible("星空与海 · 1")
            scene.assertBottomActions("全屏", "收藏", "追更", "下载", "评论")
            windowWidth.intValue = 360
            scene.preview("illust-compact-actions", 18)
            scene.assertBottomActions("全屏", "收藏", "追更", "下载", "评论")
            scene.click("展开快捷操作")
            scene.preview("illust-quick-actions", 20)
            scene.assertVisible("收藏设置")
            assertTrue(back.back())
            windowWidth.intValue = TabletSceneData.WIDTH
            scene.preview()
            scene.assertVisible("作品详情")
            scene.click("评论")
            scene.preview("comments")
            scene.assertVisible("晚安。")
            scene.assertVisible("回信 3")
            scene.click("展开 4 条回复")
            scene.preview()
            scene.assertVisible("回信 4")
            scene.click("最新在前")
            scene.preview()
            scene.click("回复")
            scene.preview("comment-reply")
            scene.click("表情")
            scene.preview("comment-emoji")
            scene.click("贴纸")
            scene.preview("comment-stamp")
            assertTrue(back.back())
            scene.preview()
            scene.assertVisible("晚安。")
            assertTrue(back.back())
        } finally {
            scene.close()
            connection.close()
            db.close()
            Locale.setDefault(initial)
        }
    }

    private suspend fun checkFirstAppearance(scene: ImageComposeScene, db: DesktopLibrary) {
        scene.preview("setup-language-system", 18)
        scene.assertVisible("选择界面语言")
        scene.click("English")
        scene.preview("setup-english", 16)
        scene.assertVisible("Choose app language")
        scene.click("繁體中文")
        scene.preview("setup-traditional", 16)
        scene.assertVisible("選擇介面語言")
        scene.click("日本語")
        scene.preview("setup-japanese", 16)
        scene.assertVisible("表示言語を選択")
        assertEquals("system", db.preferences.value.language)
        assertEquals(Locale.SIMPLIFIED_CHINESE, Locale.getDefault())
        scene.click("简体中文")
        scene.preview("setup-language", 18)
        scene.click("下一步")
        scene.preview("setup-theme", 42)
        scene.assertVisible("主题模式")
        scene.click("应用并继续")
        scene.preview(frames = 16)
        assertTrue(db.appearanceReady.value)
        assertEquals("zh", db.preferences.value.language)
    }

    private suspend fun checkAppearance(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        scene.click("外观风格向导")
        scene.preview("setup-full")
        scene.click("English")
        scene.preview()
        repeat(3) {
            scene.click("Next")
            scene.preview(frames = 36)
        }
        scene.assertVisible("Navigation bar")
        scene.assertVisible("Floating pill")
        scene.assertVisible("Following")
        scene.click("Floating pill, Drag vertically to switch tabs")
        scene.preview("wizard-navigation-english", 18)
        repeat(3) {
            assertTrue(back.back())
            scene.preview(frames = 36)
        }
        scene.assertVisible("Choose app language")
        assertTrue(back.back())
        scene.preview()
        assertEquals("zh", db.preferences.value.language)
        assertEquals(BottomNavBarStyle.DOCKED.value, db.preferences.value.bottomNavBarStyle)
        scene.click("外观风格向导")
        scene.preview()
        for ((step, label) in listOf(
            "theme" to "主题模式", "color" to "色彩风格", "navigation" to "导航栏样式",
            "cards" to "作品卡片样式", "columns" to "瀑布流列数",
        )) {
            scene.click("下一步")
            scene.preview("wizard-$step", 40)
            scene.assertVisible(label)
            if (step == "navigation") {
                scene.click("悬浮胶囊, 上下滑动胶囊切换页面")
                scene.preview("wizard-navigation-floating", 20)
                assertEquals(BottomNavBarStyle.DOCKED.value, db.preferences.value.bottomNavBarStyle)
            }
        }
        scene.click("保存更改")
        scene.preview(frames = 18)
        scene.assertVisible("主题与色彩")
        assertEquals(BottomNavBarStyle.FLOATING_CAPSULE.value, db.preferences.value.bottomNavBarStyle)
        scene.click("贴边栏")
        scene.preview()
        assertEquals(BottomNavBarStyle.DOCKED.value, db.preferences.value.bottomNavBarStyle)
    }

    private suspend fun checkDesktopOptions(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        assertEquals(0, clipboardReads)
        scene.click("剪贴板链接提示")
        scene.preview("clipboard", 16)
        assertTrue(db.preferences.value.clipboardLinkPrompt)
        assertEquals(1, clipboardReads)
        scene.assertVisible("检测到小说链接")
        scene.click("剪贴板链接提示")
        scene.preview()
        assertFalse(db.preferences.value.clipboardLinkPrompt)
        scene.click("桌面与壁纸")
        scene.preview("wallpaper", 18)
        scene.click("定时自动更换壁纸")
        scene.preview("wallpaper-consent", 18)
        assertFalse(db.preferences.value.autoWallpaper)
        assertTrue(back.back())
        scene.preview()
        assertFalse(db.preferences.value.autoWallpaper)
        scene.click("定时自动更换壁纸")
        scene.preview()
        scene.click("确定")
        scene.preview("wallpaper-options", 20)
        assertTrue(db.preferences.value.autoWallpaper)
        assertTrue(wallpaperCalls.isEmpty())
        scene.click("6 小时")
        scene.preview()
        assertEquals(0, db.preferences.value.wallpaperInterval)
        scene.click("立即更换一次壁纸")
        scene.preview()
        assertEquals(1, wallpaperCalls.size)
        assertTrue(db.preferences.value.lastWallpaperId > 0L)
        scene.click("定时自动更换壁纸")
        scene.preview()
        assertFalse(db.preferences.value.autoWallpaper)
    }

    private suspend fun checkStorage(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        scene.click("下载与存储")
        scene.preview("storage", 20)
        scene.assertVisible("存储空间")
        scene.click("插画下载命名模板")
        scene.preview("name-illustration", 20)
        scene.click("{author_id}")
        scene.preview()
        scene.click("保存")
        scene.preview(frames = 20)
        assertTrue(db.preferences.value.fileTemplate.endsWith("{author_id}"))
        scene.click("小说下载命名")
        scene.preview("name-novel", 20)
        scene.fill("{title}-{id}")
        scene.preview()
        scene.click("系列导出")
        scene.preview()
        scene.fill("{series}-{date}")
        scene.preview("name-series", 12)
        scene.click("保存")
        scene.preview(frames = 18)
        assertEquals("{title}-{id}", db.preferences.value.novelFileTemplate)
        assertEquals("{series}-{date}", db.preferences.value.seriesFileTemplate)
        scene.click("清除缓存")
        scene.preview("storage-confirm", 18)
        scene.assertVisible("清除缓存？")
        assertTrue(back.back())
        scene.preview(frames = 18)
        scene.assertVisible("存储空间")
    }

    private suspend fun checkImageViewer(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        scene.click("星空与海 · 1")
        scene.preview("tour-image", 27)
        scene.click("跳过")
        scene.preview("detail", 16)
        db.save(db.preferences.value.copy(theme = "dark"))
        scene.preview("detail-dark", 16)
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
        scene.preview("detail-actions-dark", 20)
        scene.assertBottomActions("全屏", "收藏", "下载", "评论", pane = true)
        db.save(db.preferences.value.copy(theme = "light"))
        scene.preview("detail-actions", 20)
        scene.assertBottomActions("全屏", "收藏", "下载", "评论", pane = true)
        assertTrue("illust" in db.preferences.value.seenTours)
        scene.click("翻译")
        scene.preview()
        assertTrue(captionTranslations.isEmpty())
        scene.click("取消")
        scene.preview()
        assertTrue(captionTranslations.isEmpty())
        scene.click("翻译")
        scene.preview()
        scene.click("开启翻译")
        scene.preview()
        scene.assertVisible("A windy night")
        scene.click("隐藏译文")
        scene.preview()
        scene.click("翻译")
        scene.preview()
        scene.assertVisible("A windy night")
        assertEquals(listOf(TabletSceneData.CAPTION), captionTranslations)
        scene.click("隐藏译文")
        scene.preview()
        scene.click("全屏")
        scene.preview("viewer-hints", 22)
        scene.assertVisible("看图手势提示")
        scene.click("知道了")
        scene.preview("viewer-actions", 20)
        scene.assertVisible("1/2")
        db.save(db.preferences.value.copy(theme = "system", bottomNavBarStyle = BottomNavBarStyle.DOCKED.value))
        scene.preview("viewer", 20)
        assertTrue("viewer" in db.preferences.value.seenTours)
        scene.assertVisible("1/2")
        scene.click("更多")
        scene.preview()
        scene.assertVisible("1 / 2")
        scene.click("放大")
        scene.preview()
        scene.assertVisible("125%")
        scene.dragDown()
        scene.preview(frames = 14)
        scene.assertVisible("125%")
        scene.click("适应窗口")
        scene.preview()
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
        scene.preview()
        scene.click("展开页码进度")
        scene.preview("viewer-scrubber")
        scene.click("收起页码进度")
        scene.preview()
        scene.click("更多")
        scene.preview()
        scene.click("下一页")
        scene.preview(frames = 24)
        scene.assertVisible("2/2")
        scene.click("更多")
        scene.preview()
        scene.assertVisible("2 / 2")
        scene.click("竖向翻页")
        scene.preview("viewer-vertical", 16)
        assertEquals(1, db.preferences.value.viewerOrientation)
        scene.assertVisible("2/2")
        scene.click("更多")
        scene.preview()
        scene.click("无缝竖向")
        scene.preview("viewer-seamless", 18)
        assertEquals(2, db.preferences.value.viewerOrientation)
        scene.assertVisible("2/2")
        scene.click("更多")
        scene.preview()
        scene.click("横向翻页")
        scene.preview(frames = 15)
        assertEquals(0, db.preferences.value.viewerOrientation)
        scene.assertVisible("2/2")
        scene.click("更多")
        scene.preview()
        scene.click("下一页")
        scene.preview("viewer-next", 24)
        scene.assertVisible("星空与海 · 2")
        scene.sendPointerEvent(PointerEventType.Scroll, Offset(640f, 400f), scrollDelta = Offset(0f, -1f))
        scene.preview("viewer-wheel")
        scene.assertVisible("115%")
        scene.click("更多")
        scene.preview()
        scene.assertVisible("1 / 1")
        scene.click("上一页")
        scene.preview(frames = 24)
        scene.assertVisible("星空与海 · 1")
        scene.assertVisible("2/2")
        assertFalse(scene.hasText("115%"))
        scene.click("更多")
        scene.preview()
        scene.click("下一页")
        scene.preview(frames = 24)
        scene.assertVisible("星空与海 · 2")
        assertTrue(back.back())
        scene.preview()
        scene.click("全屏")
        scene.preview(frames = 18)
        scene.dragDown()
        scene.preview("viewer-pull-dismiss", 22)
        scene.assertVisible("全屏")
        scene.click("评论")
        scene.preview("comments-actions")
        scene.assertVisible("晚安。")
        scene.preview("comments")
        scene.click("表情")
        scene.preview("emoji")
        scene.click("贴纸")
        scene.preview("stickers")
        assertTrue(back.back())
        scene.preview()
        assertTrue(back.back())
        scene.preview()
        assertTrue(back.back())
        scene.preview()
    }

    private fun ImageComposeScene.clickableCheckbox(): SemanticsNode {
        fun checkbox(node: SemanticsNode): SemanticsNode? =
            if (node.config.getOrNull(SemanticsProperties.Role) == Role.Checkbox && SemanticsActions.OnClick in node.config) node
            else node.children.firstNotNullOfOrNull(::checkbox)
        return semanticsOwners.firstNotNullOf { checkbox(it.unmergedRootSemanticsNode) }
    }

    private suspend fun checkDownloadRemoval(
        scene: ImageComposeScene, entries: MutableStateFlow<List<Download>>, removals: List<Pair<Download, Boolean>>,
    ) {
        val option = "同时删除已保存的文件"
        val saved = entries.value
        scene.click("删除")
        scene.preview()
        scene.assertVisible(option)
        val bounds = scene.clickableCheckbox().boundsInRoot
        suspend fun hover(point: Offset) = with(scene) {
            sendPointerEvent(PointerEventType.Move, point, type = PointerType.Mouse)
            preview()
            render(System.nanoTime()).use { it.toComposeImageBitmap().toPixelMap() }
        }
        val idle = hover(Offset.Zero)
        val over = hover(bounds.center)
        val x = bounds.center.x.toInt()
        val y = bounds.top.toInt() + 3
        assertNotEquals("勾选行应有悬停反馈", idle[x, y], over[x, y])
        for (cx in listOf(bounds.left.toInt() + 1, bounds.right.toInt() - 2)) {
            for (cy in listOf(bounds.top.toInt() + 1, bounds.bottom.toInt() - 2)) {
                assertEquals("悬停底色溢出圆角", idle[cx, cy], over[cx, cy])
            }
        }
        hover(Offset.Zero)
        scene.click(option)
        scene.preview()
        scene.click("取消")
        scene.preview()
        assertTrue(removals.isEmpty())
        scene.click("删除")
        scene.preview()
        scene.assertVisible("移除下载记录，保留已保存的文件。")
        scene.click("删除", textOnly = true)
        scene.preview()
        assertEquals(listOf(saved.first() to false), removals)
        scene.click("小说")
        scene.preview(frames = 18)
        scene.click("删除")
        scene.preview()
        scene.click(option)
        scene.preview()
        scene.click("删除", textOnly = true)
        scene.preview()
        scene.assertVisible("核对旧下载文件")
        scene.assertVisible(saved.last().files.single())
        assertEquals(listOf(saved.first() to false), removals)
        scene.click("取消")
        scene.preview()
        assertEquals(listOf(saved.first() to false), removals)
        scene.click("删除")
        scene.preview()
        scene.click(option)
        scene.preview()
        scene.click("删除", textOnly = true)
        scene.preview()
        scene.click("删除", textOnly = true)
        scene.preview()
        assertEquals(listOf(saved.first() to false, saved.last() to true), removals)
        scene.click("作品")
        scene.preview(frames = 18)
        entries.value = listOf(saved.first().copy(state = "running", progress = .3f))
        scene.preview()
        scene.click("取消下载")
        scene.preview()
        scene.assertVisible("取消下载")
        assertFalse(scene.hasText(option))
        scene.click("取消")
        entries.value = saved
        scene.preview()
    }

    private suspend fun checkDownloadCoversAndLinks(
        scene: ImageComposeScene, entries: MutableStateFlow<List<Download>>, saved: List<String>,
    ) {
        val original = entries.value
        val missing = original.first().copy(
            key = missingKey, files = emptyList(),
            work = works.first().copy(id = missingKey.id, title = "缺页样例", cover = remoteCover,
                pages = listOf(remoteCover), originals = listOf(remoteCover), pageCount = 2),
        )
        entries.value = listOf(missing)
        scene.preview()
        scene.assertVisible("缺页样例")
        entries.value = listOf(missing.copy(files = listOf("", "")))
        scene.preview()
        scene.click("缺页样例")
        scene.preview("downloads-missing")
        scene.assertVisible("本地图片缺失或不可读，请重新下载。")
        assertEquals(emptyList<DownloadPage>(), localCovers)
        assertEquals(0, remoteCovers)
        entries.value = listOf(missing.copy(files = listOf("", "2.jpg")))
        scene.preview()
        assertEquals(listOf(DownloadPage(missingKey, 1, missing.owner)), localCovers)
        assertEquals(0, remoteCovers)
        entries.value = original
        scene.preview()

        val urls = List(3) { "https://i.pximg.net/img-original/fixture-$it.jpg" }
        val first = original.first().copy(work = works.first().copy(originals = urls.take(2), pageCount = 2))
        val other = works[1].copy(originals = urls.takeLast(1), pageCount = 1)
        entries.value = listOf(first, Download(first.key.copy(id = other.id), other, first.owner, "running", .3f))
        scene.preview()
        scene.click("筛选下载")
        scene.preview()
        scene.click("已完成")
        scene.preview()
        scene.click("导出原图链接")
        scene.preview()
        scene.click("保存链接到文本文件")
        scene.preview("download-links-filtered")
        scene.assertVisible("本次导出：1 个作品，2 条链接")
        entries.value = emptyList()
        scene.preview()
        scene.click("导出全部作品（忽略筛选）")
        scene.preview("download-links-all")
        scene.assertVisible("本次导出：2 个作品，3 条链接")
        scene.click("保存链接到文本文件")
        scene.preview()
        assertEquals(listOf(urls.joinToString("\n")), saved)
        entries.value = original
        scene.preview()
        scene.click("筛选下载")
        scene.preview()
        scene.click("重置筛选")
        scene.preview()
    }

    private suspend fun checkLocalReading(
        scene: ImageComposeScene, back: BackStack, db: DesktopLibrary, events: Channel<String>, book: Download,
    ) {
        fun firstLine(): String? {
            val lines = mutableListOf<Pair<Float, String>>()
            fun visit(node: SemanticsNode) {
                val bounds = node.boundsInRoot
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().forEach {
                    if (bounds.height > 0f && it.text.startsWith("行")) lines += bounds.top to it.text
                }
                node.children.forEach(::visit)
            }
            scene.semanticsOwners.forEach { visit(it.unmergedRootSemanticsNode) }
            return lines.minByOrNull { it.first }?.second
        }
        scene.click("小说")
        scene.preview("downloads-novels", frames = 18)
        scene.assertVisible("海边的灯塔 · 3")
        scene.assertVisible("TXT")
        val path = book.files.single()
        db.put(book)
        db.savePosition(book.key.id, path, 700, "local-reader")
        db.flushPositions()
        val file = File(path)
        val original = file.readBytes()
        val stamp = file.lastModified()
        try {
            file.writeBytes(byteArrayOf(0x41, 0x81.toByte()))
            check(file.setLastModified(stamp))
            events.send("open")
            scene.preview(frames = 20)
            scene.assertVisible("无法打开本地文件。请返回下载页检查文件或重新下载。")
            assertTrue(back.back())
            scene.preview()
            assertEquals(700, db.position(book.key.id, path))
        } finally {
            file.writeBytes(original)
            check(file.setLastModified(stamp))
        }
        events.send("open")
        scene.preview("reader-local-picker", 20)
        scene.assertVisible("行140")
        assertEquals("行140", firstLine())
        assertTrue(back.back())
        scene.preview()
        db.savePosition(0, path, 5, "local-reader")
        scene.click("小说")
        scene.preview(frames = 18)
        scene.click("海边的灯塔 · 3")
        scene.preview("reader-local-download", 20)
        scene.assertVisible("行001")
        assertEquals("行001", firstLine())
        assertEquals(5, db.recentReading().single { it.sourceKey == path }.offset)
        assertTrue(back.back())
        scene.preview()
    }

    private suspend fun checkReader(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        scene.click("作品")
        scene.preview("manga")
        scene.click("小说")
        scene.preview("novels")
        scene.click("沿岸故事")
        scene.preview("series")
        scene.assertVisible("整系列 · EPUB · 进行中")
        scene.assertBottomActions("追更", "下载")
        scene.assertVisible("灯塔、潮汐与沿海小镇。")
        scene.click("下载")
        scene.preview("series-export")
        scene.assertVisible("下载失败 · 重试")
        scene.assertVisible("进行中")
        scene.click("自选")
        scene.preview("series-partial")
        assertFalse(scene.hasText("下载失败 · 重试"))
        scene.assertVisible("TXT")
        scene.assertVisible("Markdown")
        assertTrue(back.back())
        scene.preview()
        scene.assertVisible("灯塔、潮汐与沿海小镇。")
        assertTrue(back.back())
        scene.preview()
        scene.assertVisible("推荐")
        scene.click("海边的灯塔 · 1")
        scene.preview("tour-novel", 27)
        scene.click("跳过")
        scene.preview("novel-detail", 12)
        scene.assertBottomActions("收藏", "追更", "下载", "评论", pane = true)
        assertTrue("novel" in db.preferences.value.seenTours)
        scene.click("开始阅读")
        scene.preview("reader-hints", 20)
        scene.assertVisible("阅读手势提示")
        scene.click("知道了")
        scene.preview("reader", 20)
        assertTrue("reader" in db.preferences.value.seenTours)
        scene.tap(640f, 400f)
        scene.preview("reader-actions", 20)
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.DOCKED.value))
        scene.preview("reader-bars", 20)
        scene.click("更多")
        scene.preview()
        scene.click("添加书签")
        scene.preview()
        assertNotNull(markers[1L])
        scene.click("更多")
        scene.preview()
        scene.click("移除书签")
        scene.preview()
        assertTrue(markers.isEmpty())
        scene.click("正文翻译")
        scene.preview("reader-translation-consent")
        assertTrue(translated.isEmpty())
        scene.click("开启翻译")
        scene.preview("reader-bilingual", 20)
        scene.assertVisible("第 1 段样例译文")
        scene.click("翻译下一段")
        scene.preview()
        scene.assertVisible("第 2 段样例译文")
        scene.click("仅看译文")
        scene.preview("reader-translated")
        scene.assertVisible("双语对照")
        scene.click("关闭翻译并返回原文")
        scene.preview(frames = 18)
        assertEquals(2, translated.size)
        scene.tap(640f, 400f)
        scene.preview(frames = 18)
        scene.click("设置")
        scene.preview("reader-settings", 18)
        scene.assertVisible("阅读设置")
        scene.assertVisible("17sp")
        scene.click("增大字号")
        scene.preview()
        assertEquals(18, db.preferences.value.readerSize)
        scene.assertVisible("18sp")
        scene.click("排版")
        scene.preview("reader-typesetting", 18)
        scene.assertVisible("导入字体")
        scene.click("粗体")
        scene.preview()
        assertEquals(700, db.preferences.value.readerWeight)
        assertTrue(back.back())
        scene.preview()
        scene.click("目录")
        scene.preview("contents", 16)
        scene.assertVisible("海边的灯塔 · 2")
        assertTrue(back.back())
        scene.preview()
        scene.click("进度")
        scene.preview("reader-progress", 18)
        scene.click("下一章")
        scene.preview("reader-next", 15)
        scene.assertVisible("海边的灯塔 · 2")
        assertTrue(back.back())
        scene.preview()
        scene.assertVisible("关注")
    }

    private suspend fun checkProfileSettings(
        scene: ImageComposeScene,
        back: BackStack,
        db: DesktopLibrary,
        resize: (Int) -> Unit,
    ) {
        scene.assertVisible("账号与内容")
        scene.assertVisible("下载管理")
        scene.assertVisible("关于与更新")
        scene.click("外观与显示")
        scene.preview("profile-appearance")
        scene.assertVisible("主题与色彩")
        scene.assertVisible("账号与内容")
        scene.assertVisible("首页")
        scene.click("展开或收起导航栏")
        scene.preview("profile-rail-expanded", 24)
        scene.assertVisible("主题与色彩")
        scene.click("悬浮胶囊")
        scene.preview("profile-rail", 20)
        assertEquals(BottomNavBarStyle.FLOATING_CAPSULE.value, db.preferences.value.bottomNavBarStyle)
        scene.assertVisible("主题与色彩")
        scene.click("贴边栏")
        scene.preview()
        assertEquals(BottomNavBarStyle.DOCKED.value, db.preferences.value.bottomNavBarStyle)
        scene.click("展开或收起导航栏")
        scene.preview(frames = 24)
        scene.click("展开或收起导航栏")
        scene.preview(frames = 24)
        scene.assertVisible("主题与色彩")
        scene.click("浏览与阅读")
        scene.preview("profile-browse", 16)
        scene.assertVisible("竖向翻页")
        resize(800)
        scene.preview("profile-medium")
        scene.assertVisible("外观与显示")
        scene.assertVisible("竖向翻页")
        resize(520)
        scene.preview("profile-narrow")
        scene.assertVisible("竖向翻页")
        resize(1280)
        scene.preview()
        val savedNetwork = db.preferences.value.networkForm()
        scene.click("网络")
        scene.preview(frames = 16)
        scene.click("手动代理")
        scene.preview()
        scene.click("首页")
        scene.preview()
        scene.click("我的")
        scene.preview("profile-network")
        scene.assertVisible("代理地址")
        scene.click("账号与内容")
        scene.preview("profile-discard")
        scene.assertVisible("放弃未保存更改？")
        assertTrue(back.back())
        scene.preview()
        scene.assertVisible("代理地址")
        scene.click("翻译设置")
        scene.preview(frames = 18)
        scene.click("自定义 LLM")
        scene.preview()
        scene.click("账号与内容")
        scene.preview()
        scene.assertVisible("放弃未保存更改？")
        scene.click("放弃修改")
        scene.preview()
        scene.assertVisible("我的收藏")
        assertEquals(savedNetwork, db.preferences.value.networkForm())
        scene.click("网络")
        scene.preview()
        scene.fill("  " + savedNetwork.imageHost + " ")
        scene.preview()
        assertTrue(back.back())
        scene.preview()
        assertEquals(savedNetwork, db.preferences.value.networkForm())
        assertFalse("等价草稿不应提示放弃", scene.hasText("放弃未保存更改？"))
        scene.assertVisible("我的收藏")
        scene.click("网络")
        scene.preview()
        assertTrue(back.back())
        scene.preview()
        scene.assertVisible("我的收藏")
    }

    private suspend fun checkAuthor(scene: ImageComposeScene, back: BackStack) {
        scene.click("查看个人主页")
        scene.preview("user", 16)
        scene.assertBottomActions("用户的收藏", "用户的关注", "批量下载")
        scene.assertVisible("@sora")
        scene.assertVisible("星空与海 · 1")
        scene.click("批量下载")
        scene.preview("user-download", 18)
        scene.assertVisible("最近 20")
        assertTrue(back.back())
        scene.preview()
        scene.click("系列")
        scene.preview("user-series", 25)
        scene.assertVisible("沿岸故事")
        scene.click("漫画系列")
        scene.preview("user-manga-series")
        scene.assertVisible("夏日旅途")
        scene.click("夏日旅途")
        scene.preview("manga-series")
        scene.assertBottomActions("追更", "查看画师")
        scene.assertVisible("看见 灯塔，遇到夏天。")
        scene.click("追更")
        scene.preview()
        scene.assertVisible("已追更")
        assertTrue(back.back())
        scene.preview()
        scene.click("小说系列")
        scene.preview()
        scene.click("沿岸故事")
        scene.preview("user-series-pane", 15)
        scene.assertBottomActions("追更", "下载", pane = true)
        scene.click("海边的灯塔 · 1")
        scene.preview("user-chapter-pane", 15)
        scene.assertBottomActions("收藏", "追更", "下载", "评论", pane = true)
        assertTrue(back.back())
        scene.preview()
        scene.assertVisible("海边的灯塔 · 2")
        assertTrue(back.back())
        scene.preview()
        scene.click("相关")
        scene.preview("user-related", 25)
        scene.assertVisible("Hana")
        assertTrue(back.back())
        scene.preview()
    }

    private suspend fun checkHomeAndReading(
        scene: ImageComposeScene,
        back: BackStack,
        db: DesktopLibrary,
        events: Channel<String>,
        externalLinks: List<String>,
    ) {
        scene.preview("tour", 25)
        scene.click("下一步")
        scene.preview("tour-feed", 20)
        scene.click("下一步")
        scene.preview(frames = 20)
        scene.assertVisible("可折叠侧栏")
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
        scene.preview("tour-floating-rail", 24)
        scene.assertVisible("上下滑动胶囊切换页面")
        assertFalse(scene.hasText("可折叠侧栏"))
        scene.click("跳过")
        scene.preview()
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.DOCKED.value))
        scene.preview("home", 14)
        assertTrue("main" in db.preferences.value.seenTours)
        db.save(db.preferences.value.copy(theme = "dark"))
        scene.preview("home-dark")
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
        scene.preview("home-rail-dark", 20)
        db.save(db.preferences.value.copy(theme = "light"))
        scene.preview("home-rail", 20)
        db.save(db.preferences.value.copy(theme = "system", bottomNavBarStyle = BottomNavBarStyle.DOCKED.value))
        scene.preview()
        events.send("palette")
        scene.preview("commands", 16)
        scene.assertVisible("↑↓ 选择 · Enter 执行 · Esc 关闭")
        scene.fill("123456")
        scene.preview("commands-id")
        scene.assertVisible("打开小说 #123456")
        scene.fill("https://www.pixiv.net/users/41")
        scene.preview("commands-link")
        scene.assertVisible("打开画师 #41")
        assertTrue(back.back())
        scene.preview()
        checkImageViewer(scene, back, db)
        checkNotifications(scene, back)
        assertEquals(listOf(PIXIV_MESSAGES_URL), externalLinks)
        checkReader(scene, back, db)
        db.savePosition(ReadingPlace(3, "", 9400, "海边的灯塔 · 3", 39))
        events.send("pixiv://novel/3")
        scene.preview("novel-wide", 15)
        scene.assertVisible("2.4万")
        scene.assertVisible("继续阅读 · 39%")
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.FLOATING_CAPSULE.value))
        scene.preview("novel-wide-actions", 18)
        scene.assertBottomActions("收藏", "追更", "下载", "评论")
        scene.assertVisible("继续阅读 · 39%")
        db.save(db.preferences.value.copy(bottomNavBarStyle = BottomNavBarStyle.DOCKED.value))
        scene.preview()
        assertTrue(back.back())
        scene.preview()
    }

    private suspend fun checkNotifications(scene: ImageComposeScene, back: BackStack) {
        scene.click("通知")
        scene.preview("notifications")
        scene.assertVisible("私信")
        scene.click("私信")
        scene.preview()
        scene.assertVisible("无法打开外部浏览器")
        scene.assertVisible("通知 0")
        fun scroll(node: SemanticsNode): Boolean =
            node.config.getOrNull(SemanticsActions.ScrollToIndex)?.action?.invoke(30) == true || node.children.any(::scroll)
        assertTrue(scene.semanticsOwners.any { scroll(it.unmergedRootSemanticsNode) })
        scene.preview()
        assertFalse(scene.hasText("通知 0"))
        scene.click("最近的关注")
        scene.preview("notification-group")
        scene.click("已失效")
        scene.preview()
        scene.assertVisible("该通知类型暂不支持应用内打开")
        scene.click("Hana 关注了你")
        scene.preview("notification-user")
        scene.assertVisible("@hana")
        repeat(2) {
            assertTrue(back.back())
            scene.preview()
        }
        scene.assertVisible("最近的关注")
        assertFalse(scene.hasText("通知 0"))
        assertTrue(back.back())
        scene.preview()
    }

    private suspend fun checkWatchlistAndBlocked(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        scene.click("追更")
        scene.preview("watchlist")
        scene.assertVisible("沿岸故事")
        scene.click("漫画")
        scene.preview("watchlist-manga")
        scene.click("取消追更")
        scene.preview()
        scene.click("撤销")
        scene.preview()
        scene.assertVisible("夏日旅途")
        assertEquals(listOf(true, false, true), watchChanges)
        assertTrue(back.back())
        scene.preview()
        db.save(db.preferences.value.copy(mutedTags = listOf("雨天"), commentFilterRules = listOf("测试词")))
        scene.click("屏蔽管理")
        scene.preview("blocked")
        scene.click("删除 雨天")
        scene.preview()
        assertTrue(db.preferences.value.mutedTags.isEmpty())
        scene.click("撤销")
        scene.preview()
        assertEquals(listOf("雨天"), db.preferences.value.mutedTags)
        assertTrue(back.back())
        scene.preview()
    }

    private suspend fun checkFanbox(scene: ImageComposeScene, back: BackStack, site: FixtureFanboxSource) {
        scene.click("FANBOX")
        scene.preview("fanbox-login")
        scene.assertVisible("需要登录 FANBOX")
        site.active = true
        scene.click("重试")
        scene.preview("fanbox-posts")
        scene.assertVisible("分享今天的速写")
        assertFalse(scene.hasText("不可显示的摘要"))
        scene.click("推荐创作者")
        scene.preview("fanbox-creators", 20)
        scene.assertVisible("记录旅途与生活")
        scene.click("投稿")
        scene.preview(frames = 20)
        scene.click("小镇散步")
        scene.preview("fanbox-article", 15)
        scene.assertVisible("春日的小镇，美好而安静。")
        scene.assertVisible("评论（2）")
        scene.assertBottomActions("查看画师", "评论", "网页打开", pane = true)
        scene.click("评论")
        scene.preview("fanbox-comments", 20)
        scene.assertVisible("晚安！")
        scene.click("查看图片")
        scene.preview("fanbox-image", 18)
        scene.assertVisible("walk.png")
        assertTrue(back.back())
        scene.preview(frames = 20)
        scene.assertVisible("春日的小镇，美好而安静。")
        scene.click("夏日画集")
        scene.preview("fanbox-plans-retry", 16)
        scene.assertVisible("需赞助解锁")
        assertFalse(scene.hasText("不可显示的正文"))
        scene.click("重试")
        scene.preview("fanbox-plans")
        assertEquals(1, site.lockedReads)
        assertEquals(2, site.planReads)
        assertFalse(scene.hasText("不可显示的正文"))
        scene.assertBottomActions("查看画师", "评论", "网页打开", pane = true)
        scene.assertVisible("需赞助解锁")
        scene.assertVisible("300 日元/月")
        scene.click("给读者的信")
        scene.preview("fanbox-web")
        scene.assertVisible("无法加载正文，请在网页中查看")
        repeat(2) {
            assertTrue(back.back())
            scene.preview()
        }
    }

    private suspend fun checkComicAndMagazine(scene: ImageComposeScene, back: BackStack, externalLinks: List<String>) {
        scene.click("pixivision")
        scene.preview("pixivision")
        scene.assertVisible("星空特辑")
        scene.click("星空特辑")
        scene.preview()
        scene.assertVisible("无法打开这篇文章")
        assertTrue(back.back())
        scene.preview()
        scene.click("pixiv COMIC")
        scene.preview("comic-home")
        scene.assertVisible("窗边的海 · 1")
        scene.click("排行")
        scene.preview("comic-weekly", 20)
        scene.assertVisible("全部周榜作品")
        scene.click("人气")
        scene.preview()
        scene.click("日常")
        scene.preview("comic-ranking")
        scene.click("日常热门作品")
        scene.preview("comic-detail")
        scene.assertBottomActions("章节", "正序")
        scene.click("正序")
        scene.preview("comic-descending")
        scene.assertBottomActions("章节", "倒序")
        scene.assertVisible("倒序")
        val before = externalLinks.toList()
        scene.click("第 6 话")
        scene.preview("comic-locked")
        scene.assertVisible("付费章节暂不支持在应用内阅读")
        assertEquals(before, externalLinks)
        scene.click("倒序")
        scene.preview()
        scene.click("第 1 话")
        scene.preview()
        assertEquals(before + "https://comic.pixiv.net/viewer/stories/1", externalLinks)
        assertTrue(back.back())
        scene.preview()
        scene.click("搜索")
        scene.preview("comic-search")
        scene.fill("窗边")
        scene.preview()
        scene.click("搜索")
        scene.preview("comic-results")
        scene.assertVisible("查找 窗边")
        scene.click("搜索")
        scene.preview()
        scene.assertVisible("查找 窗边")
        repeat(2) {
            assertTrue(back.back())
            scene.preview()
        }
    }

    private suspend fun checkPersonalLibrary(scene: ImageComposeScene, back: BackStack, db: DesktopLibrary) {
        scene.click("我的收藏")
        scene.preview("bookmarks")
        scene.click("私密")
        scene.preview()
        scene.click("批量管理收藏")
        scene.preview()
        scene.click("星空与海 · 1")
        scene.preview()
        scene.click("批量编辑收藏")
        scene.preview("bookmark-edit")
        scene.assertVisible("#夜读")
        assertTrue(back.back())
        scene.preview()
        assertTrue(back.back())
        scene.preview()
        editingBookmarks = true
        scene.click("批量管理收藏")
        scene.preview()
        for (id in 2..3) {
            scene.click("星空与海 · $id")
            scene.preview()
        }
        scene.assertVisible("已选 2 项")
        scene.click("批量编辑收藏")
        scene.preview()
        scene.click("#夜读")
        scene.preview()
        scene.click("保存")
        scene.preview()
        scene.assertVisible("已选 1 项")
        scene.click("批量编辑收藏")
        scene.preview()
        scene.click("保存")
        scene.preview()
        editingBookmarks = false
        assertEquals(listOf(2L, 3L, 2L).map { Triple(it, true, listOf("夜读")) }, bookmarkEdits)
        assertTrue(back.back())
        scene.preview()
        db.remember(works.first())
        db.remember(works.last(), later = true)
        scene.click("浏览历史")
        scene.preview("history")
        scene.assertVisible("星空与海 · 1")
        scene.click("清空")
        scene.preview()
        scene.assertVisible("暂无作品浏览记录")
        scene.click("撤销")
        scene.preview()
        scene.assertVisible("星空与海 · 1")
        assertTrue(back.back())
        scene.preview()
        scene.click("稍后再看")
        scene.preview("read-later")
        scene.assertVisible("星空与海 · 36")
        assertTrue(back.back())
        scene.preview()
    }

    private suspend fun ImageComposeScene.preview(name: String? = null, frames: Int = 10) {
        repeat(frames) {
            render(System.nanoTime()).close()
            delay(32)
        }
        if (name == null) return
        render(System.nanoTime()).use { image ->
            if (name == "detail" || name == "detail-dark") {
                // 固定宽窗样例中，头图与标题左对齐。四角应透出栏底色，边缘中段仍为图片。
                val pixels = image.toComposeImageBitmap().toPixelMap()
                val background = pixels[1080, 72]
                val surface = pixels[1080, 84]
                assertNotEquals("$name 详情卡片底色", background, surface)
                assertEquals("$name 卡片外角", background, pixels[868, 79])
                assertEquals("$name 右侧留白", background, pixels[1274, 222])
                for (x in listOf(883, 1249)) {
                    assertEquals("$name 上圆角 x=$x", surface, pixels[x, 94])
                    assertEquals("$name 下圆角 x=$x", surface, pixels[x, 349])
                    assertNotEquals("$name 图片边缘 x=$x", surface, pixels[x, 222])
                }
                assertNotEquals(surface, pixels[1080, 94])
                assertNotEquals(surface, pixels[1080, 349])
            }
            requireNotNull(image.encodeToData()).use { data ->
                assertTrue("Empty frame $name", data.size > 5000)
                out.mkdirs()
                File(out, "$name.png").writeBytes(data.bytes)
                if (name in setOf("home", "home-dark", "setup-language", "setup-english", "setup-theme", "disclaimer", "login", "detail", "detail-dark")) {
                    checkTabletGeometry(File(out, "$name.tsv"), semanticsOwners.first().unmergedRootSemanticsNode)
                }
            }
        }
    }

    private suspend fun ImageComposeScene.dragDown(x: Float = 640f) {
        sendPointerEvent(PointerEventType.Press, Offset(x, 250f), type = PointerType.Touch)
        repeat(9) { index ->
            sendPointerEvent(PointerEventType.Move, Offset(x, 280f + 30f * index), type = PointerType.Touch)
            preview(frames = 1)
        }
        sendPointerEvent(PointerEventType.Release, Offset(x, 520f), type = PointerType.Touch)
    }

    private fun ImageComposeScene.tap(x: Float, y: Float) {
        val point = Offset(x, y)
        sendPointerEvent(PointerEventType.Press, point, type = PointerType.Mouse)
        sendPointerEvent(PointerEventType.Release, point, type = PointerType.Mouse)
    }

    private fun ImageComposeScene.assertBottomActions(vararg labels: String, pane: Boolean = false) {
        val positions = mutableMapOf<String, Offset>()
        fun visit(node: SemanticsNode, button: Boolean = false) {
            val center = node.boundsInRoot.center
            // 收藏统计和操作栏可能同时出现在窗口底部，只对真正的按钮校验顺序和几何。
            val inButton = button || (node.config.getOrNull(SemanticsProperties.Role) == Role.Button &&
                node.config.getOrNull(SemanticsActions.OnClick)?.action != null)
            if (inButton && center.y in (TabletSceneData.HEIGHT - 76f)..(TabletSceneData.HEIGHT - 12f)) {
                node.config.getOrNull(SemanticsProperties.Text).orEmpty().forEach { label ->
                    if (label.text in labels) {
                        assertNull("重复的底栏操作 ${label.text}", positions.put(label.text, center))
                    }
                }
            }
            node.children.forEach { visit(it, inButton) }
        }
        semanticsOwners.forEach { visit(it.unmergedRootSemanticsNode) }
        val row = labels.map {
            assertTrue("底部缺少 $it，实际为 $positions", it in positions)
            positions.getValue(it)
        }
        if (pane) assertTrue("操作越过详情栏 $positions", row.first().x > TabletSceneData.WIDTH * 0.6f)
        row.zipWithNext().forEach { (a, b) ->
            assertTrue("操作顺序错误 $positions", a.x < b.x)
            assertEquals(a.y, b.y, 1f)
        }
    }

    private fun ImageComposeScene.hasText(label: String): Boolean {
        fun includes(node: SemanticsNode): Boolean = node.config.getOrNull(SemanticsProperties.Text).orEmpty()
            .any { it.text == label } || node.children.any(::includes)
        return semanticsOwners.any { includes(it.unmergedRootSemanticsNode) }
    }

    private fun ImageComposeScene.assertVisible(label: String) {
        assertTrue("Not rendered: $label", hasText(label))
    }

    private fun ImageComposeScene.fill(value: String) {
        fun input(node: SemanticsNode): Boolean {
            val change = node.config.getOrNull(SemanticsActions.SetText)?.action
            if (change != null) return change(androidx.compose.ui.text.AnnotatedString(value))
            return node.children.any(::input)
        }
        assertTrue("No text field", semanticsOwners.any { input(it.unmergedRootSemanticsNode) })
    }

    private fun ImageComposeScene.click(label: String, minX: Float = 0f, textOnly: Boolean = false) {
        val labels = mutableListOf<String>()
        fun clickNode(node: SemanticsNode, fallback: (() -> Boolean)?): Boolean {
            val action = node.config.getOrNull(SemanticsActions.OnClick)?.action ?: fallback
            val titles = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                if (textOnly) emptyList() else node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            labels.addAll(titles)
            if (label in titles && action != null && node.boundsInRoot.center.x >= minX) return action()
            return node.children.any { clickNode(it, action) }
        }
        val found = semanticsOwners.any { clickNode(it.unmergedRootSemanticsNode, null) }
        assertTrue("Missing $label in ${labels.take(60)}", found)
    }
}
