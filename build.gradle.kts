import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

// 顶层构建文件：声明插件版本，模块各自 apply
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.multiplatform) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

// 两个构建共用源码模块。正式 APK 只配置 Android 目标，输出与独立桌面构建隔离。
configure(listOf("models", "interaction", "labels", "components", "readerui", "libraryui", "browseui").map { project(":core:$it") }) {
    val module = name
    layout.buildDirectory.set(rootProject.layout.buildDirectory.dir("android-$module"))
    apply(plugin = "org.jetbrains.kotlin.multiplatform")
    val composeModule = module != "models" && module != "interaction"
    if (composeModule) {
        apply(plugin = "org.jetbrains.kotlin.plugin.compose")
        apply(plugin = "org.jetbrains.compose")
    }
    if (composeModule && module != "labels") {
        // 编译插件把稳定性配置路径标记为内部选项。显式跟踪内容，防止缓存沿用旧的卡片重组规则。
        val stabilityConfig = rootProject.layout.projectDirectory.file("compose_stability.conf")
        extensions.configure<ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(stabilityConfig)
        }
        tasks.withType<KotlinCompilationTask<*>>().configureEach {
            inputs.file(stabilityConfig).withPropertyName("composeStability").withPathSensitivity(PathSensitivity.NONE)
        }
    }
    apply(plugin = "com.android.kotlin.multiplatform.library")
    extensions.configure<KotlinMultiplatformExtension> {
        jvmToolchain(21)
        (targets.getByName("android") as KotlinMultiplatformAndroidLibraryTarget).apply {
            namespace = "com.pixiv.reader.multiplatform.core.$module"
            compileSdk = 37
            minSdk = 26
            compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
            if (module == "labels") androidResources.enable = true
            withHostTest {}
        }
        sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
    }
}

// 在配置阶段只读取声明的项目依赖，检查架构时无需解析外部构件。
val checkModuleDependencies = tasks.register("checkModuleDependencies") {
    group = "verification"
    description = "检查模块依赖方向与循环依赖"
    // Android 测试配置会自动依赖自身的主产物，只检查生产配置。
    val production = Regex("(debug|release|commonMain|androidMain)?(api|implementation|compileOnly|runtimeOnly)", RegexOption.IGNORE_CASE)
    val graph = rootProject.subprojects.associate { module ->
        module.path to module.configurations
            .filter { production.matches(it.name) }
            .flatMap { it.dependencies.withType<ProjectDependency>() }
            .map { it.path }
            .distinct()
    }
    doLast {
        val checked = mutableSetOf<String>()
        val stack = mutableListOf<String>()
        fun visit(source: String) {
            check(source !in stack) { "循环依赖 ${(stack + source).joinToString(" → ")}" }
            if (!checked.add(source)) return
            stack.add(source)
            for (target in graph.getValue(source)) {
                val allowed = when {
                    source == ":app" -> true
                    source in setOf(":core:models", ":core:labels") -> false
                    source == ":core:interaction" -> target == ":core:models"
                    source == ":core:components" -> target in setOf(":core:models", ":core:labels")
                    source in setOf(":core:readerui", ":core:libraryui", ":core:browseui") -> target == ":core:components"
                    source.startsWith(":feature:") -> target.startsWith(":core:")
                    source.startsWith(":core:") -> target.startsWith(":core:") || target.startsWith(":lib:")
                    else -> target.startsWith(":lib:")
                }
                check(allowed) { "禁止模块依赖 $source → $target" }
                visit(target)
            }
            stack.removeAt(stack.lastIndex)
        }
        graph.keys.forEach(::visit)
        logger.lifecycle("模块依赖检查通过，共 ${graph.values.sumOf { it.size }} 条项目依赖")
    }
}

project(":app").tasks.matching { it.name == "check" }.configureEach {
    dependsOn(checkModuleDependencies)
}
