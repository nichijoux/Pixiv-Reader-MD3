import java.util.zip.ZipFile
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.compose")
}

val jvmHelpers = tasks.register<Sync>("jvmHelpers") {
    from(rootProject.file("../feature/user/src/main/java")) { include("**/state/OfflineChangelog.kt") }
    into(layout.buildDirectory.dir("generated/jvmHelpers"))
}
val tabletSamples = tasks.register<Sync>("tabletSamples") {
    from(rootProject.file("../app/src/androidTest/java")) { include("**/TabletSceneData.kt", "**/TabletTextMetrics.kt") }
    into(layout.buildDirectory.dir("generated/tabletSamples"))
}

kotlin {
    jvmToolchain(21)
    sourceSets.main { kotlin.srcDir(jvmHelpers) }
    sourceSets.test {
        kotlin.srcDir(rootProject.file("checks/fixtures/download"))
        kotlin.srcDir(tabletSamples)
        kotlin.srcDir(rootProject.file("checks/fixtures/paging"))
    }
}
val fontTools = sourceSets.create("fontTools")
dependencies {
    implementation(project(":sharedApp"))
    implementation(project(":core:design"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:novel"))
    implementation(project(":core:download"))
    implementation(compose.desktop.currentOs)
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    val xz = "org.tukaani:xz:1.10"
    implementation(xz)
    add(fontTools.implementationConfigurationName, xz)
    // 模块的 Compose 编译插件也会检查工具源集，压缩时无需加载 Compose。
    add(fontTools.compileOnlyConfigurationName, "org.jetbrains.compose.runtime:runtime:${libs.versions.composeMultiplatform.get()}")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:${libs.versions.coroutines.get()}")
    testImplementation(libs.junit)
    testImplementation(project(":feature:library"))
    testImplementation(project(":core:browseui"))
    testImplementation(project(":core:interaction"))
}

val cjkFile = "fonts/NotoSansCJK-wght-400-900.otf.ttc"
val compressedFonts = layout.buildDirectory.dir("generated/compressedFonts")
val compressFonts = tasks.register<JavaExec>("compressFonts") {
    val source = file("src/main/resources/$cjkFile")
    val target = compressedFonts.get().file("$cjkFile.xz").asFile
    inputs.file(source)
    outputs.file(target)
    classpath = fontTools.runtimeClasspath
    mainClass.set("com.pixiv.reader.desktop.CompressFonts")
    args(source, target)
}
sourceSets.main { resources.exclude(cjkFile) }
tasks.processResources {
    from(compressFonts) { into("fonts") }
    from(rootProject.files("../changelogs/history.json", "../CHANGELOG.md")) { into("release") }
    from(rootProject.file("../docs/assets/favicon.svg")) { rename { "pixiv-reader.svg" } }
}

val desktopVersion = providers.gradleProperty("desktopVersion").orElse(libs.versions.pixivReader)
version = desktopVersion.get()

tasks.test {
    systemProperty("liveImage", providers.gradleProperty("liveImage").orElse("false").get())
    systemProperty("pixiv.desktop.version", desktopVersion.get())
}

tasks.jar {
    manifest.attributes["Implementation-Version"] = desktopVersion.get()
}

val iconFolder = layout.buildDirectory.dir("generated/icons")
val distributionIcon = tasks.register<JavaExec>("distributionIcon") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.pixiv.reader.desktop.DistributionIcon")
    args(iconFolder.get().asFile.absolutePath)
    outputs.dir(iconFolder)
}

compose.desktop {
    application {
        mainClass = "com.pixiv.reader.desktop.MainKt"
        jvmArgs += "-Dpixiv.desktop.version=${desktopVersion.get()}"
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe, TargetFormat.Deb, TargetFormat.Rpm)
            packageName = "PixivReader"
            // Compose 在所有宿主上都检查 Windows 的三段数字版本。
            packageVersion = providers.gradleProperty("windowsPackageVersion").getOrElse(desktopVersion.get())
            description = "Pixiv Reader"
            vendor = "Pixiv Reader"
            modules("java.sql", "java.net.http", "jdk.crypto.ec", "jdk.unsupported", "java.naming", "java.management", "java.xml", "jdk.charsets")
            windows {
                iconFile.set(iconFolder.map { it.file("pixiv.ico") })
                menuGroup = "Pixiv Reader"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "2386eed2-ee82-4190-8b32-adfdf99c1f94"
            }
            linux {
                // Debian 将 ~ 后缀排在同版本正式版之前。
                packageVersion = desktopVersion.get().replace('-', '~')
                iconFile.set(iconFolder.map { it.file("pixiv.png") })
                debMaintainer = "Pixiv Reader"
                packageName = "pixiv-reader"
                menuGroup = "Graphics"
                shortcut = true
            }
        }
    }
}

val desktopOS = System.getProperty("os.name")
val desktopArch = when (val arch = System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x64"
    "aarch64" -> "arm64"
    else -> arch
}

val distributionTasks = tasks.withType<AbstractJPackageTask>().matching {
    it.name in setOf("createDistributable", "packageMsi", "packageExe", "packageDeb", "packageRpm")
}
distributionTasks.configureEach { dependsOn(distributionIcon) }

// Linux 的 SQLite 分 glibc 和 musl。无法确认运行时时保留原始依赖。
val linuxGnu = desktopOS.startsWith("Linux") && File(System.getProperty("java.home"), "release").let {
    it.isFile && "LIBC=\"gnu\"" in it.readLines()
}
if (desktopArch == "x64" && (desktopOS.startsWith("Windows") || linuxGnu)) {
    // Compose 每次调用 jpackage 前都会清空资源目录，也没有暴露 dpkg 的环境变量。
    // 复用便携版的完整镜像，仅接管安装器生成，保留插件配置的输出、版本和 WiX 工具链。
    val image = layout.buildDirectory.dir("compose/binaries/main/app/PixivReader")
    val installers = if (linuxGnu) setOf("packageDeb") else setOf("packageExe", "packageMsi")
    val tools = objects.newInstance<InstallerTools>()
    distributionTasks.matching { it.name in installers }.configureEach {
        dependsOn("createDistributable")
        inputs.dir(image)
        val type = name.removePrefix("package").lowercase()
        val jdk = File(javaHome.get())
        val module = jdk.resolve("jmods/jdk.jpackage.jmod")
        if (!linuxGnu) inputs.file(module)
        actions.clear()
        doLast {
            val output = destinationDir.get().asFile
            output.mkdirs()
            val resources = temporaryDir.resolve("resources")
            if (!linuxGnu) {
                val template = ZipFile(module).use { zip ->
                    val entry = zip.getEntry("classes/jdk/jpackage/internal/resources/main.wxs")
                    zip.getInputStream(entry).bufferedReader().use { it.readText() }
                }
                val media = "Cabinet=\"Data.cab\" EmbedCab=\"yes\""
                check(media in template) { "当前 JDK 的 WiX 模板不兼容，请检查 main.wxs" }
                resources.mkdirs()
                resources.resolve("main.wxs").writeText(template.replace(media, "$media CompressionLevel=\"high\""))
            }
            tools.operations.exec {
                executable = jdk.resolve(if (linuxGnu) "bin/jpackage" else "bin/jpackage.exe").absolutePath
                args("--type", type, "--app-image", image.get().asFile, "--dest", output,
                    "--name", packageName.get(), "--app-version", packageVersion.get(),
                    "--description", packageDescription.get(), "--vendor", packageVendor.get(),
                    "--icon", iconFile.get().asFile)
                if (linuxGnu) {
                    environment("DPKG_DEB_COMPRESSOR_TYPE", "xz")
                    environment("DPKG_DEB_COMPRESSOR_LEVEL", "6")
                    args("--linux-shortcut", "--linux-package-name", linuxPackageName.get(),
                        "--linux-deb-maintainer", linuxDebMaintainer.get(), "--linux-menu-group", linuxMenuGroup.get())
                } else {
                    environment("PATH", wixToolsetDir.get().asFile.absolutePath + File.pathSeparator + System.getenv("PATH"))
                    args("--resource-dir", resources, "--win-dir-chooser", "--win-per-user-install",
                        "--win-shortcut", "--win-menu", "--win-menu-group", winMenuGroup.get(),
                        "--win-upgrade-uuid", winUpgradeUuid.get())
                }
            }
        }
    }

    val runtime = configurations.runtimeClasspath.get()
    val modules = listOf("material-icons-core-desktop", "material-icons-extended-desktop", "sqlite-jdbc", "jna")
    val libraries = modules.map { module ->
        runtime.incoming.artifactView {
            componentFilter { it is ModuleComponentIdentifier && it.module == module }
        }.files
    }
    val originals = files(libraries)
    val otherJars = files(tasks.jar, runtime).filter { it.extension == "jar" } - originals
    val output = layout.buildDirectory.dir("distributionLibraries")
    val distributionLibraries = tasks.register<JavaExec>("distributionLibraries") {
        classpath = sourceSets["test"].runtimeClasspath
        mainClass.set("com.pixiv.reader.desktop.DistributionLibraries")
        inputs.files(otherJars, originals).withPathSensitivity(PathSensitivity.NAME_ONLY)
        inputs.property("os", desktopOS)
        inputs.property("arch", desktopArch)
        outputs.files(libraries.map { library -> output.map { it.file(library.singleFile.name) } })
        args(output.get().asFile, if (linuxGnu) "linux" else "windows")
        argumentProviders.add(CommandLineArgumentProvider {
            libraries.map { it.singleFile.absolutePath } + otherJars.asPath
        })
    }
    // Compose 在项目求值后追加默认依赖。待它完成，再替换各 jpackage 任务中用于计算文件名的原件。
    afterEvaluate {
        distributionTasks.configureEach {
            val unmodified = objects.fileCollection().from(files.from.toList()) - originals
            files.setFrom(unmodified, distributionLibraries)
            val packageJars = files
            doFirst {
                check(packageJars.files.intersect(originals.files).isEmpty()) { "打包输入仍包含裁剪前的依赖" }
            }
        }
    }
}

interface InstallerTools {
    @get:Inject val operations: ExecOperations
}

// 使用安装包相同的应用镜像，保留 Linux 启动器和内置运行时辅助程序的执行位。
fun AbstractArchiveTask.portable(platform: String) {
    group = "distribution"
    dependsOn("createDistributable")
    archiveBaseName.set("PixivReader")
    archiveVersion.set(desktopVersion)
    archiveClassifier.set("$platform-$desktopArch")
    destinationDirectory.set(layout.buildDirectory.dir("compose/binaries/main/portable"))
    from(layout.buildDirectory.dir("compose/binaries/main/app")) { include("PixivReader/**") }
}
if (desktopOS.startsWith("Windows")) {
    tasks.register<Zip>("packagePortable") { portable("windows") }
} else if (desktopOS.startsWith("Linux")) {
    tasks.register<Tar>("packagePortable") {
        portable("linux")
        archiveExtension.set("tar.gz")
        compression = Compression.GZIP
        eachFile {
            if (file.canExecute()) permissions { unix("755") }
        }
    }
}
