import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.compose")
}

val jvmHelpers = tasks.register<Sync>("jvmHelpers") {
    from(rootProject.file("../core/common/src/main/java")) { include("**/parse/ImageReverseSearch.kt") }
    from(rootProject.file("../feature/discover/src/main/java")) { include("**/state/SearchDates.kt") }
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
    sourceSets.test { kotlin.srcDir(tabletSamples) }
}
dependencies {
    implementation(project(":sharedApp"))
    implementation(project(":core:design"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:novel"))
    implementation(project(":core:download"))
    implementation(compose.desktop.currentOs)
    implementation("net.java.dev.jna:jna-platform:5.19.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:${libs.versions.coroutines.get()}")
    testImplementation(libs.junit)
    testImplementation(project(":feature:library"))
}

tasks.processResources {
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

tasks.matching { it.name in setOf("createDistributable", "packageMsi", "packageExe", "packageDeb", "packageRpm") }
    .configureEach { dependsOn(distributionIcon) }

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

// 使用安装包相同的应用镜像，保留 Linux 启动器和内置运行时辅助程序的执行位。
val desktopOS = System.getProperty("os.name")
val desktopArch = when (val arch = System.getProperty("os.arch")) {
    "amd64", "x86_64" -> "x64"
    "aarch64" -> "arm64"
    else -> arch
}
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
