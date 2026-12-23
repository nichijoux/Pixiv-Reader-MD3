package com.pixiv.reader.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.Density
import com.pixiv.reader.core.ui.theme.PixivReaderTheme
import com.pixiv.reader.shared.design.BackStack
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.shared.design.LocalBackStack
import com.pixiv.reader.shared.design.TabletScaffold
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.swing.Swing

@OptIn(ExperimentalComposeUiApi::class)
class TabletRenderTest {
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
