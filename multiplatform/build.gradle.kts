import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.android.multiplatform) apply false
}

val screenModules = setOf(":core:readerui", ":core:libraryui", ":core:browseui")
val shared = screenModules + setOf(":core:models", ":core:interaction", ":core:labels", ":core:domain", ":core:novel", ":core:components", ":core:design", ":feature:browse", ":feature:reader", ":feature:library", ":sharedApp")
val withAndroid = providers.gradleProperty("androidTarget").map(String::toBooleanStrict).orElse(false)
val checkModuleDependencies = tasks.register("checkModuleDependencies") {
    group = "verification"
    description = "校验共享代码及每个目标的项目依赖方向"
    doLast {
        val production = Regex("(?i).*(api|implementation|compileOnly|runtimeOnly)$")
        val edges = subprojects.associate { from ->
            from.path to from.configurations.filter {
                production.matches(it.name) && !it.name.contains("test", ignoreCase = true)
            }.flatMap { it.dependencies.withType<ProjectDependency>().map { d -> d.path } }.toSet()
        }
        val visited = mutableSetOf<String>()
        val active = mutableSetOf<String>()
        fun visit(from: String) {
            check(from !in active) { "发现循环依赖：$active → $from" }
            if (!visited.add(from)) return
            active.add(from)
            for (dest in edges.getValue(from)) {
                val allowed = when {
                    from == ":desktopApp" -> dest == ":sharedApp" || dest.startsWith(":core:")
                    from == ":sharedApp" -> dest.startsWith(":feature:") || dest.startsWith(":core:")
                    from.startsWith(":feature:") -> dest.startsWith(":core:")
                    from in setOf(":core:models", ":core:labels") -> false
                    from in setOf(":core:domain", ":core:interaction") -> dest == ":core:models"
                    from == ":core:components" -> dest in setOf(":core:models", ":core:labels")
                    from in screenModules -> dest == ":core:components"
                    from.startsWith(":core:") -> dest.startsWith(":core:") || dest.startsWith(":lib:")
                    else -> dest.startsWith(":lib:")
                }
                check(allowed && (from !in shared || dest in shared)) { "非法依赖：$from → $dest" }
                visit(dest)
            }
            active.remove(from)
        }
        edges.keys.forEach(::visit)
    }
}

subprojects {
    group = "com.pixiv.reader"
    tasks.matching { it.name == "check" }.configureEach { dependsOn(checkModuleDependencies) }
    if (path in shared) {
        apply(plugin = "org.jetbrains.kotlin.multiplatform")
        val composeModule = path !in setOf(":core:models", ":core:interaction", ":core:domain", ":core:novel")
        if (composeModule) {
            apply(plugin = "org.jetbrains.kotlin.plugin.compose")
            apply(plugin = "org.jetbrains.compose")
        }
        if (path == ":core:components" || path in screenModules) {
            // 编译插件把稳定性配置路径标记为内部选项。显式跟踪内容，防止缓存沿用旧的卡片重组规则。
            val stabilityConfig = rootProject.layout.projectDirectory.file("../compose_stability.conf")
            extensions.configure<ComposeCompilerGradlePluginExtension> {
                stabilityConfigurationFiles.add(stabilityConfig)
            }
            tasks.withType<KotlinCompilationTask<*>>().configureEach {
                inputs.file(stabilityConfig).withPropertyName("composeStability").withPathSensitivity(PathSensitivity.NONE)
            }
        }
        if (withAndroid.get()) apply(plugin = "com.android.kotlin.multiplatform.library")
        val modulePath = path
        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(21)
            jvm("desktop")
            if (withAndroid.get()) {
                (targets.getByName("android") as KotlinMultiplatformAndroidLibraryTarget).apply {
                    namespace = "com.pixiv.reader.multiplatform" + modulePath.replace(':', '.')
                    compileSdk = 37
                    minSdk = 26
                    if (modulePath == ":core:labels") androidResources.enable = true
                    if (file("src/commonTest").isDirectory) withHostTest {}
                    compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
                }
            }
            if (modulePath in setOf(":core:models", ":core:interaction", ":core:domain") && providers.gradleProperty("verifyPortable").isPresent) js { nodejs() }
            sourceSets.commonTest.dependencies { implementation(kotlin("test")) }
        }
    }
}
