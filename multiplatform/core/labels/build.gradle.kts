import com.android.build.api.variant.KotlinMultiplatformAndroidComponentsExtension
import javax.xml.parsers.DocumentBuilderFactory
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

plugins { id("org.jetbrains.compose") }

// 桌面与平板共读四套原始资源。桌面独有入口和确实不同的系统操作才单独维护。
val languages = listOf("values", "values-en", "values-zh-rTW", "values-ja")
val desktop = extensions.getByType<KotlinMultiplatformExtension>().targets.findByName("desktop") != null
val desktopLabels = layout.projectDirectory.dir("src/desktopLabels")
val generatedLabels = layout.buildDirectory.dir("generated/tabletLabels")
val modules = listOf("core", "feature").flatMap { parent ->
    projectDir.resolve("../../../$parent").listFiles().orEmpty().filter { it.isDirectory }
} + projectDir.resolve("../../../app")
val labelFolders = modules.map { it.resolve("src/main/res") } + projectDir.resolve("src/sharedLabels")
val stringFiles = labelFolders.filter { it.isDirectory }.flatMap { folder ->
    languages.flatMap { folder.resolve(it).listFiles().orEmpty().filter { file -> file.extension == "xml" } }
}
val tabletLabels = tasks.register("tabletLabels") {
    val files = stringFiles
    inputs.files(files).withPathSensitivity(PathSensitivity.ABSOLUTE)
    inputs.property("desktop", desktop)
    if (desktop) inputs.dir(desktopLabels).withPathSensitivity(PathSensitivity.RELATIVE)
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
                // Android 用 %% 转义格式串中的百分号，Compose 资源只会替换占位符。
                add(name, text.replace("%%", "%"), localized)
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
            if (desktop) {
                read(desktopLabels.file("$lang/platform.xml").asFile) { name, text, _ ->
                    check(entries.put(name, text) != null) { "缺少被覆盖的平板文案 $lang/$name" }
                }
                read(desktopLabels.file("$lang/desktop.xml").asFile) { name, text, _ ->
                    check(entries.put(name, text) == null) { "桌面文案与平板文案重名 $lang/$name" }
                }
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

// Android 的区域设置可以只覆盖一棵组合树。直接引用原生资源 ID，避免改变进程语言和运行时按名称反射。
abstract class AndroidLabels : DefaultTask() {
    // 各语言文件可能同名，目录也决定生成结果。
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.ABSOLUTE)
    abstract val xml: ConfigurableFileCollection

    @get:OutputDirectory abstract val res: DirectoryProperty
    @get:OutputDirectory abstract val bindings: DirectoryProperty

    @TaskAction
    fun generate() {
        val parser = DocumentBuilderFactory.newInstance().apply {
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }.newDocumentBuilder()
        val names = sortedSetOf<String>()
        val groups = xml.files.groupBy { it.parentFile.name }
        for ((locale, files) in groups) {
            val document = parser.newDocument()
            val root = document.createElement("resources")
            document.appendChild(root)
            for (file in files.sortedBy { it.path }) {
                val strings = parser.parse(file).getElementsByTagName("string")
                for (i in 0 until strings.length) {
                    val node = strings.item(i)
                    if (locale == "values") names.add(node.attributes.getNamedItem("name").nodeValue)
                    root.appendChild(document.importNode(node, true))
                }
            }
            val target = res.file("$locale/shared.xml").get().asFile
            target.parentFile.mkdirs()
            javax.xml.transform.TransformerFactory.newInstance().newTransformer().transform(
                javax.xml.transform.dom.DOMSource(document),
                javax.xml.transform.stream.StreamResult(target),
            )
        }
        val file = bindings.file("AndroidStringIds.kt").get().asFile
        file.parentFile.mkdirs()
        file.bufferedWriter().use { writer ->
            writer.appendLine("package com.pixiv.reader.shared.design")
            writer.appendLine("import com.pixiv.reader.multiplatform.core.labels.R")
            // 以首字母分派，避免全部文案的 when 编译成单个超长 JVM 方法。
            val groupsByInitial = names.groupBy { it.first() }
            writer.appendLine("internal fun androidStringId(key: String): Int = when (key.firstOrNull()) {")
            for (initial in groupsByInitial.keys) {
                writer.appendLine("    '$initial' -> string_$initial(key)")
            }
            writer.appendLine("    else -> error(\"Unknown Android string: \$key\")")
            writer.appendLine("}")
            for ((initial, keys) in groupsByInitial) {
                writer.appendLine("private fun string_$initial(key: String): Int = when (key) {")
                for (name in keys) writer.appendLine("    \"$name\" -> R.string.$name")
                writer.appendLine("    else -> error(\"Unknown Android string: \$key\")")
                writer.appendLine("}")
            }
        }
    }
}

plugins.withId("com.android.kotlin.multiplatform.library") {
    val nativeLabels = tasks.register<AndroidLabels>("androidLabels") {
        xml.from(stringFiles)
        bindings.set(layout.buildDirectory.dir("generated/androidStringIds"))
    }
    extensions.configure<KotlinMultiplatformAndroidComponentsExtension> {
        onVariants { it.sources.res?.addGeneratedSourceDirectory(nativeLabels, AndroidLabels::res) }
    }
    extensions.configure<KotlinMultiplatformExtension> {
        sourceSets.getByName("androidMain").kotlin.srcDir(nativeLabels.flatMap { it.bindings })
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
                    if (name.startsWith("appearance_setup_") || name.startsWith("main_tab_") ||
                        name.startsWith("me_nav_bar_style") || name in common
                    ) put(name, node.textContent)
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

extensions.configure<KotlinMultiplatformExtension> {
    sourceSets.matching { it.name == "desktopMain" }.configureEach {
        kotlin.srcDir(previewStrings)
    }
    sourceSets.commonMain {
        dependencies {
            val compose = libs.versions.composeMultiplatform.get()
            api("org.jetbrains.compose.runtime:runtime:$compose")
            implementation("org.jetbrains.compose.ui:ui:$compose")
            api("org.jetbrains.compose.components:components-resources:$compose")
        }
    }
}
