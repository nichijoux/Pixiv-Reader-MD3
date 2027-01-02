import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import java.io.File
import java.util.Properties

abstract class GenerateChangelogAssetTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val changelogFile: RegularFileProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val historyFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val dir = outputDir.get().asFile
        dir.mkdirs()
        changelogFile.get().asFile.copyTo(File(dir, "CHANGELOG.md"), overwrite = true)
        historyFile.get().asFile.copyTo(File(dir, "history.json"), overwrite = true)
    }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    id("pixiv.android.pdf-assets")
}

// Release 签名：keystore.properties（gitignore，本地）存在时启用；缺失则产出未签名 APK
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) load(f.inputStream())
}
val hasReleaseSigning = keystoreProps.getProperty("storeFile") != null

val v7aOnly = providers.gradleProperty("v7aOnly").getOrElse("false").toBooleanStrict()
if (v7aOnly) {
    // 保留第一次构建的 64 位 APK 与 R8 映射文件。
    layout.buildDirectory.set(layout.projectDirectory.dir("build/v7a"))
}

android {
    namespace = "com.pixiv.reader.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.pixiv.reader"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // 正式版使用标签发布流程的编码规则，预发布版仍由 CI 注入名称和版本码。
        val stable = libs.versions.pixivReader.get()
        val (major, minor, patch) = stable.split('.').map(String::toInt)
        val stableCode = (major * 10000 + minor * 100 + patch) * 1000 + 999
        versionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: stableCode
        versionName = providers.gradleProperty("versionName").getOrElse(stable)
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                // JKS 格式：本机 JBR JDK 的 keytool 生成，AGP 需显式指定否则默认按 PKCS12 读取
                storeType = "JKS"
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // R8 混淆 + 压缩：dex 从 ~64MB 降到 ~25MB；规则见 proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    splits {
        abi {
            isEnable = true
            reset()
            if (v7aOnly) include("armeabi-v7a") else include("arm64-v8a", "x86_64")
            isUniversalApk = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }

    androidResources {
        localeFilters += listOf(
            "en", "en-rAU", "en-rCA", "en-rGB", "en-rIN",
            "ja",
            "zh", "zh-rCN", "zh-rHK", "zh-rTW",
        )
    }

    packaging {
        jniLibs.useLegacyPackaging = true
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "META-INF/gradle/incremental.annotation.processors"
            // pdfbox 传递依赖 BouncyCastle 的资源文件（后量子加密参数表 + x509 校验文案，
            // PDF 导出完全用不到，未压缩约 8MB 死重；BC 类本身仍在 dex 中由 R8 裁剪）
            excludes += "org/bouncycastle/**"
        }
    }
}

// Compose 编译器稳定性配置：读取根目录 compose_stability.conf，把 Gson 解析模型与共享 UI 模型声明为 stable
composeCompiler {
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_stability.conf"))
}

val generateChangelogAsset = tasks.register<GenerateChangelogAssetTask>("generateChangelogAsset") {
    changelogFile.set(rootProject.layout.projectDirectory.file("CHANGELOG.md"))
    historyFile.set(rootProject.layout.projectDirectory.file("changelogs/history.json"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            generateChangelogAsset,
            GenerateChangelogAssetTask::outputDir,
        )
    }
}

dependencies {
    // core 层
    implementation(project(":core:common"))
    implementation(project(":core:interaction"))
    implementation(project(":core:network"))
    implementation(project(":core:download"))
    implementation(project(":core:database"))
    implementation(project(":core:datastore"))
    implementation(project(":core:ui"))
    implementation(project(":core:browseui"))
    implementation(project(":core:libraryui"))
    implementation(project(":core:comment"))
    implementation(project(":core:detail"))

    // feature 层
    implementation(project(":feature:auth"))
    implementation(project(":feature:home"))
    implementation(project(":feature:discover"))
    implementation(project(":feature:illust"))
    implementation(project(":feature:viewer"))
    implementation(project(":feature:novel"))
    implementation(project(":feature:reader"))
    implementation(project(":feature:user"))
    implementation(project(":feature:bookmark"))
    implementation(project(":feature:watchlist"))
    implementation(project(":feature:notification"))
    implementation(project(":feature:manga"))
    implementation(project(":feature:follow"))
    implementation(project(":feature:onboarding"))
    implementation(project(":feature:fanbox"))
    implementation(project(":feature:comic"))

    // 基础设施
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.hilt.android)
    // 组合根 pane 槽位内 hiltViewModel()（系列 pane VM 由 app 层创建）
    implementation(libs.hilt.lifecycle.viewmodel.compose)
    implementation(libs.coil)
    implementation(libs.xz)
    implementation(libs.androidx.work.runtime.ktx)
    ksp(libs.hilt.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.pdfbox)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
