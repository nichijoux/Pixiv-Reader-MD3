import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins { id("org.jetbrains.compose") }

// 桌面与平板共读四套原始资源。桌面独有入口和确实不同的系统操作才单独维护。
val languages = listOf("values", "values-en", "values-zh-rTW", "values-ja")
val desktopLabels = layout.projectDirectory.dir("src/commonMain/composeResources")
val generatedLabels = layout.buildDirectory.dir("generated/tabletLabels")
val tabletLabels = tasks.register("tabletLabels") {
    val modules = listOf("core", "feature").flatMap { parent ->
        rootProject.file("../$parent").listFiles().orEmpty().filter { it.isDirectory }
    } + rootProject.file("../app")
    val files = modules.map { it.resolve("src/main/res") }.filter { it.isDirectory }.flatMap { folder ->
        languages.flatMap { folder.resolve(it).listFiles().orEmpty().filter { file -> file.extension == "xml" } }
    }
    inputs.files(files).withPathSensitivity(PathSensitivity.ABSOLUTE)
    inputs.dir(desktopLabels).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(generatedLabels)
    doLast {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        fun read(xml: File, add: (String, String, Boolean) -> Unit) {
            val nodes = parser.parse(xml).documentElement.childNodes
            for (i in 0 until nodes.length) {
                val node = nodes.item(i)
                if (node.nodeName != "string") continue
                val name = node.attributes.getNamedItem("name").nodeValue
                val localized = node.attributes.getNamedItem("translatable")?.nodeValue != "false"
                val text = node.textContent.replace("\\'", "'").replace("\\@", "@")
                add(name, text, localized)
            }
        }
        val fixed = mutableMapOf<String, String>()
        var reference = emptySet<String>()
        for (lang in languages) {
            val entries = sortedMapOf<String, String>()
            files.filter { it.parentFile.name == lang }.forEach { file ->
                read(file) { key, text, localized ->
                    if (!localized && lang == "values") fixed[key] = text
                    check(entries.put(key, text) == null) { "平板资源键重复 $lang/$key ($file)" }
                }
            }
            if (lang == "values") reference = entries.keys.toSet()
            else fixed.forEach { (name, value) -> entries.putIfAbsent(name, value) }
            check(entries.keys == reference) { "平板资源不一致 $lang，缺少 ${reference - entries.keys}，多出 ${entries.keys - reference}" }
            read(desktopLabels.file("$lang/platform.xml").asFile) { name, text, _ ->
                check(entries.put(name, text) != null) { "缺少被覆盖的平板文案 $lang/$name" }
            }
            read(desktopLabels.file("$lang/desktop.xml").asFile) { name, text, _ ->
                check(entries.put(name, text) == null) { "桌面文案与平板文案重名 $lang/$name" }
            }
            val result = generatedLabels.get().file("$lang/tablet.xml").asFile
            result.parentFile.mkdirs()
            result.bufferedWriter().use { writer ->
                writer.appendLine("<resources>")
                entries.forEach { (key, text) ->
                    val value = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    writer.appendLine("    <string name=\"$key\">$value</string>")
                }
                writer.appendLine("</resources>")
            }
        }
    }
}

compose.resources {
    customDirectory("commonMain", tabletLabels.map { generatedLabels.get() })
    publicResClass = true
    packageOfResClass = "com.pixiv.reader.shared.resources"
}

// 局部语言预览不改 JVM 的默认区域，也不影响正在执行的网络请求。只生成向导用到的键。
val previewStrings = tasks.register("previewStrings") {
    dependsOn(tabletLabels)
    val sources = languages.map { lang -> generatedLabels.get().file("$lang/tablet.xml").asFile }
    inputs.dir(generatedLabels).withPathSensitivity(PathSensitivity.RELATIVE)
    val generated = layout.buildDirectory.dir("generated/previewStrings")
    outputs.dir(generated)
    doLast {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        val common = setOf("onboarding_skip", "tour_prev", "onboarding_next", "tour_step_counter", "core_language_japanese",
            "favorite", "unfavorite", "follow", "following")
        val texts = sources.map { xml ->
            buildMap {
                val nodes = parser.parse(xml).getElementsByTagName("string")
                for (index in 0 until nodes.length) {
                    val node = nodes.item(index)
                    val name = node.attributes.getNamedItem("name").nodeValue
                    if (name.startsWith("appearance_setup_") || name in common) put(name, node.textContent)
                }
            }
        }
        fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("$", "\\$").replace("\n", "\\n") + "\""
        val file = generated.get().file("PreviewStrings.kt").asFile
        file.parentFile.mkdirs()
        file.writeText(buildString {
            appendLine("package com.pixiv.reader.shared.design")
            appendLine("import com.pixiv.reader.shared.resources.*")
            appendLine("internal val previewLabels by lazy { mapOf(")
            for (key in texts.first().keys.sorted()) {
                val values = texts.joinToString { quote(it.getValue(key)) }
                appendLine("    Res.string.$key to listOf($values),")
            }
            appendLine(") }")
        })
    }
}

val tabletTheme = tasks.register<Sync>("tabletTheme") {
    from(rootProject.file("../core/ui/src/main/java/com/pixiv/reader/core/ui/theme")) {
        include("Color.kt", "ColorStyle.kt", "ExtendedColors.kt", "Motion.kt", "Dimens.kt", "Durations.kt", "Shapes.kt", "Type.kt")
    }
    from(rootProject.file("../core/ui/src/main/java/com/pixiv/reader/core/ui/component/input")) {
        include("PressScale.kt", "SegmentedButtonLabel.kt", "AccentIconBadge.kt", "SettingsCard.kt")
    }
    from(rootProject.file("../core/ui/src/main/java/com/pixiv/reader/core/ui/component/card")) { include("SeriesBookCover.kt") }
    from(rootProject.file("../core/ui/src/main/java/com/pixiv/reader/core/ui/component/layout")) { include("SectionHeader.kt") }
    from(rootProject.file("../core/ui/src/main/java/com/pixiv/reader/core/ui/component/feedback")) { include("AppTour.kt") }
    filter { line: String ->
        if (line == "import androidx.compose.material3.Text")
            "import com.pixiv.reader.shared.design.TabletText as Text" else line
    }
    into(layout.buildDirectory.dir("generated/tabletTheme"))
}
val jvmCalendar = tasks.register<Sync>("jvmCalendar") {
    from(rootProject.file("../core/ui/src/main/java")) { include("**/list/DatePickerMillis.kt") }
    filter { line: String -> if (line.startsWith("fun ")) "actual $line" else line }
    into(layout.buildDirectory.dir("generated/calendar"))
}

val jvmNumbers = tasks.register<Sync>("jvmNumbers") {
    from(rootProject.file("../core/common/src/main/java")) { include("**/format/NumberFormat.kt") }
    filter { line: String -> if (line.startsWith("fun formatFileSize(")) "actual $line" else line }
    into(layout.buildDirectory.dir("generated/numbers"))
}

val jvmCaption = tasks.register<Sync>("jvmCaption") {
    from(rootProject.file("../core/ui/src/main/java")) { include("**/text/CaptionHtmlParser.kt") }
    filter { line: String ->
        when {
            line.startsWith("fun parseCaptionHtml(") || line.startsWith("fun extractPlainTextFromCaptionHtml(") -> "actual $line"
            line.startsWith("    onLinkClick: ") -> line.replace(" = {},", ",")
            line.startsWith("    onUrlClick: ") -> line.replace(" = null,", ",")
            else -> line
        }
    }
    into(layout.buildDirectory.dir("generated/caption"))
}

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.matching { it.name == "desktopMain" || it.name == "androidMain" }.configureEach {
        kotlin.srcDir(jvmCalendar)
        kotlin.srcDir(jvmNumbers)
        kotlin.srcDir(jvmCaption)
        dependencies { implementation(libs.jsoup) }
    }
    sourceSets.commonMain {
        kotlin.srcDir(tabletTheme)
        kotlin.srcDir(previewStrings)
        dependencies {
            api(project(":core:domain"))
            api("com.svenjacobs.reveal:reveal-core:${libs.versions.reveal.get()}")
            api("org.jetbrains.compose.runtime:runtime:1.12.2")
            api("org.jetbrains.compose.foundation:foundation:1.12.2")
            api("org.jetbrains.compose.ui:ui:1.12.2")
            api("org.jetbrains.compose.material3:material3:1.12.0-alpha03")
            api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            api("org.jetbrains.compose.components:components-resources:1.12.2")
        }
    }
}
