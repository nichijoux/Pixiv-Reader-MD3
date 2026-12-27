package com.pixiv.reader.desktop

import androidx.compose.ui.semantics.SemanticsNode
import com.pixiv.reader.app.TabletSceneData
import com.pixiv.reader.app.writeTabletMetrics
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Assert.assertTrue

/** 安卓 API 36 模拟器实测的固定样例。比较首行基线，允许不同字体后端最多一像素取整差。 */
internal fun checkTabletGeometry(file: File, root: SemanticsNode) {
    val rows = writeTabletMetrics(file, root)
    fun expect(label: String, x: Int, baseline: Int, width: Int, lines: String = label.length.toString()) {
        val matches = rows.filter { it.label == label }
        assertTrue("${file.name} $label 期望 ($x, $baseline) 宽 $width 分行 $lines，实际 $matches", matches.any {
            abs(it.x.roundToInt() - x) <= 1 && abs(it.baseline.roundToInt() - baseline) <= 1 &&
                abs(it.width - width) <= 1 && it.lineEnds == lines
        })
    }
    when (file.nameWithoutExtension) {
        "home", "home-dark" -> {
            expect("首页", 36, 187, 24)
            expect("为你推荐", 336, 98, 56)
            expect("关注", 424, 98, 28)
            expect("蓝色", 488, 98, 28)
            expect("星空与海 · 1", 332, 279, 74)
            expect("星空与海 · 9", 332, 729, 74)
        }
        "detail", "detail-dark" -> {
            expect("首页", 36, 187, 24)
            expect("星空与海 · 1", 119, 279, 74)
            expect("星空与海 · 9", 119, 729, 74)
            // 新卡片相对原平板样例左移、下移各 12dp，内容宽度和行距保持不变。
            val inset = 12
            expect("星空与海 · 1", 893 - inset, 395 + inset, 107)
            expect("评论", 1210 - inset, 630 + inset, 24)
            expect("翻译", 927 - inset, 709 + inset, 24)
            val caption = rows.single { it.label == TabletSceneData.CAPTION }
            assertTrue("简介需要两个汉字的首行缩进 $caption", abs(caption.firstLineLeft - 28f) <= 1f)
        }
        "login" -> {
            expect("Pixiv Reader", 573, 306, 134)
            expect("登录 Pixiv", 609, 404, 62)
            expect("网络设置", 612, 566, 56)
        }
        "disclaimer" -> {
            expect("免责声明与使用须知", 276, 106, 198)
            expect("同意并继续", 605, 714, 70)
            expect("不同意并退出", 598, 770, 84)
        }
        "setup-language" -> {
            expect("选择界面语言", 276, 186, 132)
            expect("简体中文", 288, 511, 56)
            expect("English", 288, 605, 47)
            expect("日本語", 288, 652, 42)
            expect("下一步", 619, 770, 42)
        }
        "setup-english" -> {
            expect("Choose app language", 276, 180, 211)
            expect("Next", 625, 769, 30)
        }
        "setup-theme" -> {
            expect("主题模式", 276, 186, 88)
            expect("暮色海岸", 304, 505, 56)
            expect("暮色海岸", 674, 505, 56)
            expect("应用并继续", 655, 770, 70)
        }
        "cards-light", "cards-dark" -> {
            expect("3P", 61, 34, 15)
            expect("Long illustration title on two lines", 22, 280, 176, "26,36")
            expect("Alice", 48, 323, 25)
            expect("A voyage to the sea", 352, 56, 334)
            expect("Bob", 388, 156, 25)
            expect("2026-03-15", 670, 155, 64)
            expect("Selected", 352, 260, 342)
            expect("Bob", 388, 364, 25)
            expect("2026-03-15", 670, 363, 64)
        }
        else -> error("没有对应的平板样例 ${file.name}")
    }
}
