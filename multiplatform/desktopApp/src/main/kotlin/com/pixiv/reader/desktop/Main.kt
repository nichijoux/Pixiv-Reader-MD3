package com.pixiv.reader.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.app.ReaderApp
import com.pixiv.reader.shared.app.ReaderNavigation
import com.pixiv.reader.shared.navigationOwner
import com.pixiv.reader.shared.design.BackStack
import com.pixiv.reader.shared.design.LocalSystemLanguage
import com.pixiv.reader.shared.resources.*
import java.awt.Dimension
import java.awt.Frame
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import kotlin.system.exitProcess
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import org.jetbrains.compose.resources.stringResource

internal fun dataDirectory(): Path {
    fun variable(name: String) = System.getenv(name)?.takeIf { it.isNotBlank() }?.let { Path.of(it) }?.takeIf { it.isAbsolute }
    val home = Path.of(System.getProperty("user.home"))
    return when {
        System.getProperty("os.name").startsWith("Windows") ->
            (variable("LOCALAPPDATA") ?: home.resolve("AppData/Local")).resolve("PixivReader")
        else -> (variable("XDG_DATA_HOME") ?: home.resolve(".local/share")).resolve("pixiv-reader")
    }
}

fun main(args: Array<String>) {
    if (System.getenv("WSL_DISTRO_NAME") != null && System.getenv("SKIKO_RENDER_API") == null &&
        System.getProperty("skiko.renderApi") == null) {
        System.setProperty("skiko.renderApi", "SOFTWARE_FAST")
    }
    val smoke = args.contentEquals(arrayOf("--smoke-test"))
    if (!smoke) {
        launchReader(args.firstOrNull().orEmpty(), dataDirectory(), false)
        // 系统浏览器调用可能令 AWT 事件线程常驻。等窗口、账号库和单实例锁都关闭后再退出。
        exitProcess(0)
    }
    val status = try {
        verifyStartup()
        0
    } catch (error: Exception) {
        error.printStackTrace()
        1
    }
    // 即使测试窗口已销毁，AWT 事件线程也可能常驻。清理临时数据后按实测结果退出。
    exitProcess(status)
}

private fun verifyStartup() {
    val temporary = Files.createTempDirectory("pixiv-reader-check-")
    try {
        launchReader("", temporary, true)
    } finally {
        Files.walk(temporary).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}

private fun launchReader(argument: String, root: Path, smoke: Boolean) {
    val events = Channel<String>(Channel.BUFFERED)
    val activate = Channel<Unit>(Channel.CONFLATED)
    val instance = DesktopInstance.open(root, argument) { data ->
        activate.trySend(Unit)
        if (data.isNotEmpty()) events.trySend(data)
    } ?: run {
        check(!smoke) { "Smoke instance could not start" }
        return
    }
    instance.use {
        val network = DesktopNetwork(root) { url ->
            ProtocolRegistration.repairWindowsCallback()
            HostActions.browse(url)
        }
        val systemLocale = Locale.getDefault()
        val messages = events.receiveAsFlow()
        val jobs = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val fonts = jobs.async(Dispatchers.Default) {
            TabletTypefaces.cjk(systemLocale.toLanguageTag(), FontWeight.Normal)
        }
        var startupVerified = !smoke
        try {
            application(exitProcessOnExit = false) {
                val windowState = rememberWindowState(width = 1280.dp, height = 800.dp)
                val back = remember { BackStack() }
                Window(
                    onCloseRequest = ::exitApplication, state = windowState, title = "Pixiv Reader",
                    onPreviewKeyEvent = { key ->
                        if (key.type != KeyEventType.KeyDown) false else when {
                            key.key == Key.Escape || key.isAltPressed && key.key == Key.DirectionLeft -> back.back()
                            key.isCtrlPressed && key.key == Key.K -> events.trySend("palette").isSuccess
                            key.isCtrlPressed && key.key == Key.O -> events.trySend("open").isSuccess
                            key.isCtrlPressed && key.key == Key.Comma -> events.trySend("settings").isSuccess
                            else -> false
                        }
                    },
                ) {
                    LaunchedEffect(window) {
                        window.minimumSize = Dimension(400, 420)
                        window.iconImages = desktopIconSizes.map { pixels ->
                            renderIcon(pixels).use { it.toComposeImageBitmap().toAwtImage() }
                        }
                        for (event in activate) {
                            window.extendedState = window.extendedState and Frame.ICONIFIED.inv()
                            window.toFront()
                            window.requestFocus()
                        }
                    }
                    val session = remember { DesktopSession(root, network, window) }
                    DisposableEffect(session) {
                        val job = jobs.launch { session.run() }
                        onDispose { job.cancel() }
                    }
                    val state by session.status.collectAsState()
                    val auth by network.state.collectAsState()
                    val owner = auth.navigationOwner
                    val navigation = remember(owner) { ReaderNavigation(owner.signedIn) }
                    val ready = state as? DesktopSession.Status.Ready
                    val fontsReady by produceState(false) {
                        fonts.await()
                        value = true
                    }
                    if (!fontsReady) {
                        Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                    } else if (ready != null && ready.generation == auth.generation) {
                        val services = ready.services
                        val prefs by services.library.preferences.collectAsState()
                        val language = prefs.language
                        key(language) {
                            val locale = if (language == "system") systemLocale else Locale.forLanguageTag(language)
                            remember(locale) { Locale.setDefault(locale) }
                            ProvideTabletFonts(locale) {
                                CompositionLocalProvider(LocalSystemLanguage provides systemLocale.toLanguageTag()) {
                                    ReaderApp(services, back, messages, isSystemInDarkTheme(), navigation, ::exitApplication)
                                }
                            }
                        }
                    } else ProvideTabletFonts {
                        PixivReaderTheme {
                            Surface(Modifier.fillMaxSize()) {
                                Box(Modifier.fillMaxSize(), Alignment.Center) {
                                    if (state == DesktopSession.Status.Failure) Text(stringResource(Res.string.desktop_failed))
                                    else CircularProgressIndicator()
                                }
                            }
                        }
                    }
                    if (smoke && fontsReady) LaunchedEffect(state) {
                        if (state is DesktopSession.Status.Ready) {
                            delay(1800)
                            check(window.isShowing && window.width > 0 && window.height > 0)
                            startupVerified = true
                            println("Pixiv Reader ready (${window.width} x ${window.height})")
                        } else if (state != DesktopSession.Status.Failure) return@LaunchedEffect
                        exitApplication()
                    }
                }
            }
        } finally {
            runBlocking { jobs.coroutineContext.job.cancelAndJoin() }
            network.connection.value.close()
            events.close()
            activate.close()
        }
        check(startupVerified) { "Startup failed" }
    }
}
