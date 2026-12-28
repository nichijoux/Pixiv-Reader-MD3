package com.pixiv.reader.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.produceState
import androidx.compose.material3.CircularProgressIndicator
import com.pixiv.reader.app.TabletSceneData
import com.pixiv.reader.desktop.PerformanceSamples.CHUNKS
import com.pixiv.reader.desktop.PerformanceSamples.COVER
import com.pixiv.reader.desktop.PerformanceSamples.ORIGINAL
import com.pixiv.reader.desktop.PerformanceSamples.OWNER
import com.pixiv.reader.desktop.PerformanceSamples.TRANSFER_CHUNKS
import com.pixiv.reader.desktop.PerformanceSamples.animation
import com.pixiv.reader.desktop.PerformanceSamples.gallery
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.data.DesktopPreviews
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.app.AppServices
import com.pixiv.reader.shared.app.ReaderApp
import com.pixiv.reader.shared.design.*
import java.lang.management.ManagementFactory
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.system.measureNanoTime
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.swing.Swing

/** 只由 checks/desktop_perf.py 在一次性目录中运行，不在单测中断言机器速度。 */
@OptIn(ExperimentalComposeUiApi::class)
object DesktopPerformance {
    private val composeMode = System.getProperty("pixiv.perf.compose")
    private var trace: ComposeTrace? = null

    @JvmStatic fun main(args: Array<String>) {
        Locale.setDefault(Locale.SIMPLIFIED_CHINESE)
        val case = args[0]
        val assets = Path.of(args[1])
        check(assets.fileName.toString().startsWith("pixiv-perf-") && assets == Path.of(System.getProperty("java.io.tmpdir")))
        if (case == "prepare") return runBlocking { PerformanceSamples.prepare(assets, args.drop(2)) }
        val root = Path.of(args[2])
        check(root.parent == assets && root.fileName.toString().startsWith("run-"))
        runBlocking {
            withTimeout(120_000) {
                if (composeMode == "trace") trace = ComposeTrace(case)
                if (case in componentCases) {
                    withContext(Dispatchers.Swing) {
                        for (phase in listOf("cold", "warm")) componentSample(case, trace).report(phase)
                    }
                    return@withTimeout
                }
                if (case == "hits") {
                    for ((pass, phase) in listOf("cold", "warm").withIndex()) previewHits(root, assets, pass).report(phase)
                    return@withTimeout
                }
                if (case == "loop") {
                    for (phase in listOf("cold", "warm")) playbackLoop(assets).report(phase)
                    return@withTimeout
                }
                val fonts = if (case == "startup") async(Dispatchers.Default) {
                    measureNanoTime { TabletTypefaces.prepare(root, Locale.getDefault()) }
                } else null
                DesktopLibrary(root, OWNER).use { library ->
                    when {
                        case.startsWith("cache-") -> cache(case, assets, library)
                        case.startsWith("batch-") -> for ((pass, phase) in listOf("cold", "warm").withIndex()) {
                            authorBatch(root, assets, library, case.substringAfter('-').toInt(), pass).report(phase)
                        }
                        else -> withContext(Dispatchers.Swing) { window(case, root, assets, library, fonts) }
                    }
                }
            }
        }
    }

    private fun Map<String, Number>.report(phase: String) {
        println("SAMPLE $phase " + entries.joinToString(" ") { "${it.key}=${it.value}" })
    }

    internal fun MutableMap<String, Number>.times(key: String, nanos: List<Long>) {
        val sorted = nanos.sorted()
        this["${key}N"] = sorted.size
        this["${key}Ms"] = (sorted[(sorted.size - 1) / 2] + sorted[sorted.size / 2]) / 2e6
        this["${key}P95"] = sorted[ceil(sorted.size * 0.95).toInt() - 1] / 1e6
    }

    // 仅在隔离进程代理已打开的 JDBC 连接。计时范围为持锁事务，排除排队、URL 校验和调度。
    private fun transactions(cache: DesktopPreviews): MutableList<Long> {
        val field = DesktopPreviews::class.java.getDeclaredField("db").apply { isAccessible = true }
        val connection = field.get(cache) as Connection
        val durations = mutableListOf<Long>()
        var start = 0L
        field.set(cache, Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Connection::class.java)) { _, method, args ->
            val boundary = method.name == "setAutoCommit"
            if (boundary) check(Thread.holdsLock(cache))
            if (boundary && args[0] == false) start = System.nanoTime()
            try {
                method.invoke(connection, *args.orEmpty()).also {
                    if (boundary && args[0] == true) durations += System.nanoTime() - start
                }
            } catch (e: InvocationTargetException) {
                throw e.targetException
            }
        })
        return durations
    }

    private suspend fun cache(case: String, assets: Path, db: DesktopLibrary) {
        val full = case == "cache-full"
        val size = if (full) 10000 else case.substringAfter('-').toInt()
        val picture = Files.readAllBytes(assets.resolve("1.jpg"))
        val payload = if (full) picture.copyOf(256 * 1024 * 1024 / size) else picture
        val cache = db.previews
        val locked = transactions(cache)
        for ((pass, phase) in listOf("cold", "warm").withIndex()) {
            locked.clear()
            val times = List(CHUNKS) { index ->
                val id = 1 + pass * CHUNKS + index + if (full) size else 0
                val url = "${COVER}seed$id.jpg"
                measureNanoTime { cache.write(url, payload, cache.generation) }
            }
            check(locked.size == CHUNKS)
            // 字节数校验也会开启读事务，持锁耗时只统计本轮写入。
            val writes = locked.toList()
            check(db.previewBytes() == size.toLong() * payload.size)
            val last = (pass + 1) * CHUNKS + if (full) size else 0
            check(payload.contentEquals(cache.read("${COVER}seed$last.jpg")))
            if (full) check(cache.read("${COVER}seed1.jpg") == null)
            buildMap<String, Number> {
                put("bytes", payload.size)
                times("write", times)
                times("locked", writes)
            }.report(phase)
        }
    }

    private suspend fun window(case: String, root: Path, assets: Path, db: DesktopLibrary, fonts: Deferred<Long>?) {
        val network = DesktopNetwork(root) { error("Offline") }
        val accounts = object : Accounts by network {
            override val state = MutableStateFlow(SessionState(Identity(OWNER, "fixture"), generation = 1))
        }
        val media = OfflineMedia(assets)
        val catalog = object : Catalog by network.sources.catalog {
            override suspend fun fetch(query: Query, cursor: String?) = Page(if (query.feed == Feed.HOME) gallery else emptyList())
            override suspend fun trending() = emptyList<Trend>()
            override suspend fun animation(id: Long) = PerformanceSamples.animation
        }
        val queue = DesktopQueue(OWNER, db, db, catalog, media, media, root.resolve("out")) { true }
        try {
            queue.start()
            val actions = object : PlatformActions by HostActions(db, null, root) {
                override suspend fun isUnmetered() = false
                override suspend fun clipboardLink() = null
                override fun resolveLink(text: String) = when (text) {
                    "pixiv://zoom" -> Destination.Viewer(gallery.first().copy(id = 71, width = 4096, height = 3072,
                        title = "原图样例", cover = ORIGINAL, pages = listOf(ORIGINAL)))
                    "pixiv://animation" -> Destination.Viewer(gallery.first().copy(id = 72, kind = Kind.UGOIRA, title = "动图样例"))
                    "pixiv://downloads" -> Destination.Downloads
                    else -> error(text)
                }
            }
            val artwork = DesktopArtwork(media, queue, previews = db.previews)
            var decoded = 0
            var shown = 0
            var pixels = 0L
            val loaded = mutableListOf<Long>()
            var originalReady = false
            val tracked = object : ArtworkLoader by artwork {
                override suspend fun load(url: String): ImageBitmap {
                    val started = System.nanoTime()
                    val image = artwork.load(url)
                    if (url.startsWith(COVER)) loaded += System.nanoTime() - started
                    if (url == ORIGINAL) {
                        check(image.width == 4096 && image.height == 3072)
                        originalReady = true
                    }
                    return image
                }

                override suspend fun animation(info: AnimationInfo): Frames {
                    val frames = artwork.animation(info)
                    check(frames.count == info.frames.size)
                    return object : Frames by frames {
                        // 播放器在每次显示后读取这一帧的时长，命中缓存时不再调用帧源。
                        override fun duration(index: Int): Int {
                            check(index == shown++ % frames.count)
                            return frames.duration(index)
                        }
                        override suspend fun frame(index: Int) = frames.frame(index).also {
                            decoded++
                            pixels += frames.byteSize(it)
                            check(index == shown % frames.count && frames.duration(index) == 40)
                            check(it.width == 960 && it.height == 540)
                        }
                    }
                }
            }
            val services = AppServices(accounts, db, catalog, queue, actions, media, tracked, DesktopConsent(root))
            val phases = if (fonts == null) listOf("cold", "warm") else listOf("startup")
            for (phase in phases) coroutineScope {
                decoded = 0
                shown = 0
                pixels = 0L
                originalReady = false
                loaded.clear()
                val stats = mutableMapOf<String, Number>()
                val events = Channel<String>(4)
                val flow = events.receiveAsFlow()
                val back = BackStack()
                val before = media.misses.get()
                val start = System.nanoTime()
                val runtime = Runtime.getRuntime()
                fun heap() = (runtime.totalMemory() - runtime.freeMemory()) / 1048576.0
                var peak = heap()
                val sampler = launch(Dispatchers.Default) {
                    while (isActive) {
                        peak = maxOf(peak, heap())
                        delay(10)
                    }
                }
                val scene = ImageComposeScene(TabletSceneData.WIDTH, TabletSceneData.HEIGHT, Density(1f),
                    coroutineContext = Dispatchers.Swing) {
                    if (fonts != null && !produceState(false) { fonts.await(); value = true }.value) {
                        CircularProgressIndicator()
                    } else ProvideTabletFonts { ReaderApp(services, back, flow, false) { error("Unexpected consent") } }
                }
                try {
                    scene.until { visible(gallery.first().title, clickable = true) }
                    if (fonts != null) {
                        stats["readyMs"] = ManagementFactory.getRuntimeMXBean().uptime
                        stats["fontMs"] = fonts.await() / 1e6
                        sampler.cancelAndJoin()
                        stats.report(phase)
                        return@coroutineScope
                    }
                    stats["readyMs"] = if (phase == "cold") ManagementFactory.getRuntimeMXBean().uptime
                        else (System.nanoTime() - start) / 1e6
                    val ready = System.nanoTime()
                    scene.until { loaded.size >= 6 }
                    stats["sixMs"] = (System.nanoTime() - ready) / 1e6
                    repeat(12) { scene.frame() }
                    val fixedScroll = case == "waterfall" && java.lang.Boolean.getBoolean("pixiv.perf.fixedScroll")
                    if (fixedScroll) {
                        // 缓存提速也会提前第一次手势，另按相同的可交互后时长比较冷滚动。
                        while (System.nanoTime() - ready < 1_000_000_000L) scene.frame()
                        stats["scrollStartMs"] = (System.nanoTime() - ready) / 1e6
                        stats["loadedAtStart"] = loaded.size
                    }
                    stats["heapStartMiB"] = heap()
                    println("ENTER")
                    val frames = mutableListOf<Long>()
                    val entered = System.nanoTime()
                    trace?.start()
                    when {
                        case == "waterfall" -> {
                            scene.scroll(5, frames) {
                                if (fixedScroll && frames.size == 50) stats["loadedAtHalf"] = loaded.size
                            }
                            check(!scene.visible(gallery.first().title))
                            check(gallery.takeLast(18).any { scene.visible(it.title) })
                            stats.times("image", loaded)
                        }
                        case == "zoom" -> {
                            events.send("pixiv://zoom")
                            scene.until { originalReady && visible("原图样例") }
                            scene.zoom(frames)
                            trace?.finish(stats)
                        }
                        case == "animation" -> {
                            events.send("pixiv://animation")
                            scene.until { decoded > 0 && visible("动图样例") }
                            if (composeMode != null) {
                                while (shown < animation.frames.size) scene.frame()
                                check(shown == animation.frames.size)
                                trace?.beginUpdates()
                            }
                            while (shown < animation.frames.size * 3) scene.frame(frames)
                            trace?.finish(stats)
                            if (composeMode != null) check(shown == animation.frames.size * 3)
                            stats["shown"] = shown
                            stats["pixelBytes"] = pixels
                            stats["decoded"] = decoded
                        }
                        else -> {
                            events.send("pixiv://downloads")
                            scene.until { visible("下载管理") }
                            if (case == "series") scene.export(queue, stats, frames)
                            else scene.progress(case.substringAfter('-').toInt(), media, queue, stats, frames)
                        }
                    }
                    stats["actionMs"] = (System.nanoTime() - entered) / 1e6
                    stats["reads"] = media.misses.get() - before
                    stats.times("frame", frames)
                    if (case == "waterfall") {
                        events.send("pixiv://downloads")
                        scene.until { visible("下载管理") }
                    } else {
                        check(back.back())
                        scene.until { visible(gallery.first().title, clickable = true) }
                    }
                    // 窗口与账号保持存活。先记录自然回收，再单独记录请求 GC 后的读数。
                    val left = System.nanoTime()
                    repeat(16) { scene.frame() }
                    delay((1000 - (System.nanoTime() - left) / 1_000_000).coerceAtLeast(0))
                    sampler.cancelAndJoin()
                    stats["heapPeakMiB"] = peak
                    stats["heapLeftMiB"] = heap()
                    println("LEFT")
                    delay(100)
                    System.gc()
                    delay(350)
                    stats["heapGcMiB"] = heap()
                    stats.report(phase)
                } finally {
                    scene.close()
                    events.close()
                }
            }
        } finally {
            queue.stop()
            network.connection.value.close()
        }
    }

    internal fun ImageComposeScene.visible(label: String, clickable: Boolean = false): Boolean {
        fun matches(node: SemanticsNode, parent: Boolean): Boolean {
            val action = parent || node.config.getOrNull(SemanticsActions.OnClick)?.action != null
            if ((!clickable || action) && !node.boundsInRoot.isEmpty &&
                (node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == label } ||
                    label in node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty())) return true
            return node.children.any { matches(it, action) }
        }
        return semanticsOwners.any { matches(it.unmergedRootSemanticsNode, false) }
    }

    internal suspend fun ImageComposeScene.frame(samples: MutableList<Long>? = null) {
        val elapsed = measureNanoTime { render(System.nanoTime()).close() }
        trace?.endFrame()
        samples?.add(elapsed)
        delay((16 - elapsed / 1_000_000).coerceAtLeast(1))
    }

    private suspend fun ImageComposeScene.until(condition: ImageComposeScene.() -> Boolean) {
        if (withTimeoutOrNull(15_000) { do { frame() } while (!condition()) } == null) {
            val labels = mutableListOf<String>()
            fun collect(node: SemanticsNode) {
                labels += node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
                labels += node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
                node.children.forEach(::collect)
            }
            semanticsOwners.forEach { collect(it.unmergedRootSemanticsNode) }
            error("等待页面超时 ${labels.take(40)}")
        }
    }

    private suspend fun ImageComposeScene.scroll(
        swipes: Int, frames: MutableList<Long>, onMove: suspend () -> Unit = {},
    ) {
        repeat(swipes) {
            sendPointerEvent(PointerEventType.Press, Offset(630f, 710f), type = PointerType.Touch)
            repeat(16) { step ->
                onMove()
                sendPointerEvent(PointerEventType.Move, Offset(630f, 680f - 30 * step), type = PointerType.Touch)
                frame(frames)
            }
            sendPointerEvent(PointerEventType.Release, Offset(630f, 230f), type = PointerType.Touch)
            repeat(4) { frame(frames) }
        }
    }

    private suspend fun ImageComposeScene.zoom(frames: MutableList<Long>) {
        fun pixels() = render(System.nanoTime()).use { it.encodeToData()!!.use { data -> data.bytes } }
        repeat(12) { frame() }
        val initial = pixels()
        trace?.beginUpdates()
        repeat(4) { cycle ->
            repeat(16) {
                val direction = if (it < 8) -1f else 1f
                sendPointerEvent(PointerEventType.Scroll, Offset(640f, 400f), scrollDelta = Offset(0f, direction))
                frame(frames)
                if (cycle == 0 && it == 7) check(!initial.contentEquals(pixels()))
            }
        }
    }

    private suspend fun ImageComposeScene.progress(
        size: Int, media: OfflineMedia, queue: DesktopQueue,
        stats: MutableMap<String, Number>, frames: MutableList<Long>,
    ) {
        val work = gallery.first().copy(title = "传输中", cover = null, originals = listOf(ORIGINAL))
        queue.enqueue(work, "original")
        val key = DownloadKey("illust", work.id, "original")
        until { queue.entries.value.first().key == key && visible("0%") }
        repeat(if (composeMode != null) 45 else 15) { frame() }
        check(queue.entries.value.size == size)
        val progress = checkNotNull(queue.progress(key))
        val publish = mutableListOf<Long>()
        suspend fun update() {
            media.nextChunk.send(Unit)
            publish += media.published.receive()
            yield()
            check(progress.value == publish.size.toFloat() / TRANSFER_CHUNKS)
        }
        trace?.beginUpdates()
        repeat(CHUNKS) { index ->
            update()
            frame(frames)
            val percent = (100f * (index + 1) / TRANSFER_CHUNKS).roundToInt()
            check(visible("$percent%")) { "进度未显示 $percent%" }
        }
        trace?.finish(stats)
        val moving = mutableListOf<Long>()
        scroll(3, moving, ::update)
        if (size >= 100) check(!visible("历史作品 $size"))
        stats.times("moving", moving)
        stats.times("publish", publish)
        media.nextChunk.send(Unit)
        val done = queue.entries.first { it.first().state == "done" }.first()
        check(done.key == key && Files.size(Path.of(done.files.single())) == 8192L * TRANSFER_CHUNKS)
        queue.forget(key)
    }

    private suspend fun ImageComposeScene.export(
        queue: DesktopQueue, stats: MutableMap<String, Number>, frames: MutableList<Long>,
    ) {
        val work = Work(81, Kind.NOVEL, "系列导出", PerformanceSamples.author, seriesId = 82)
        val start = System.nanoTime()
        queue.enqueueSeries(work, "docx", PerformanceSamples.chapters, true)
        while (queue.entries.value.first().state in setOf("queued", "running")) frame(frames)
        stats["exportMs"] = (System.nanoTime() - start) / 1e6
        val done = queue.entries.value.single()
        check(done.state == "done")
        val file = Path.of(done.files.single())
        stats["fileBytes"] = Files.size(file)
        queue.forget(done.key)
    }
}
